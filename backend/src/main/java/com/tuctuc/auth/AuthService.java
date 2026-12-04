package com.tuctuc.auth;

import com.tuctuc.common.api.ApiException;
import com.tuctuc.common.audit.AuditWriter;
import com.tuctuc.common.ids.UuidGenerator;
import com.tuctuc.common.security.CurrentActor;
import com.tuctuc.common.security.AccessActor;
import com.tuctuc.common.security.UserSummary;
import com.tuctuc.usuarios.UserRepository;
import com.tuctuc.usuarios.UserService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class AuthService {
    private final UserRepository users;
    private final AuthRepository sessions;
    private final JwtIssuer tokens;
    private final PasswordEncoder passwords;
    private final CurrentActor actors;
    private final UuidGenerator ids;
    private final AuditWriter audit;
    private final Clock clock;
    private final AuthSecurityProperties properties;
    private final TransactionTemplate transactions;
    private final SecureRandom random = new SecureRandom();
    private final String timingHash;

    public AuthService(UserRepository users, AuthRepository sessions, JwtIssuer tokens, PasswordEncoder passwords,
                       CurrentActor actors, UuidGenerator ids, AuditWriter audit, Clock clock,
                       AuthSecurityProperties properties, PlatformTransactionManager manager) {
        this.users = users; this.sessions = sessions; this.tokens = tokens; this.passwords = passwords;
        this.actors = actors; this.ids = ids; this.audit = audit; this.clock = clock; this.properties = properties;
        transactions = new TransactionTemplate(manager);
        timingHash = passwords.encode("Timing check; not an account or credential");
    }

    public LoginResult login(String identifier, String password, String remoteAddress) {
        var result = transactions.execute(status -> {
            var now = clock.instant();
            var normalized = UserRepository.normalize(identifier);
            var networkBucket = digest("IP\n" + remoteAddress);
            if (sessions.attempt(networkBucket, now, now.minus(properties.getLoginWindow())) > properties.getLoginIpMaxAttempts()) {
                return Attempt.<LoginResult>failure(HttpStatus.TOO_MANY_REQUESTS, "LOGIN_RATE_LIMIT", "Demasiados intentos; inténtalo más tarde");
            }
            var bucket = digest("USER\n" + remoteAddress + "\n" + normalized);
            int attempt = sessions.attempt(bucket, now, now.minus(properties.getLoginWindow()));
            if (attempt > properties.getLoginMaxAttempts()) {
                return Attempt.<LoginResult>failure(HttpStatus.TOO_MANY_REQUESTS, "LOGIN_RATE_LIMIT", "Demasiados intentos; inténtalo más tarde");
            }
            var account = users.forLogin(normalized);
            var hash = account.map(UserRepository.Account::passwordHash).orElse(timingHash);
            boolean matches = password != null && password.getBytes(StandardCharsets.UTF_8).length <= 72
                    && passwords.matches(password, hash);
            if (!matches || account.isEmpty() || !account.get().active()) {
                return Attempt.<LoginResult>failure(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Credenciales inválidas");
            }
            var user = account.get();
            var sessionId = ids.newId();
            var expiry = now.plus(properties.getRefreshTtl());
            var refresh = randomToken();
            sessions.createSession(sessionId, user.id(), now, expiry);
            sessions.createRefresh(ids.newId(), sessionId, digest(refresh), now, expiry);
            sessions.clearAttempts(bucket);
            audit.record(user.id(), "AUTH_SESSION", sessionId, "LOGIN_SUCCEEDED", null);
            return Attempt.success(response(user, sessionId, refresh, expiry));
        });
        return result.require();
    }

    public LoginResult refresh(String refresh) {
        if (!validRefreshShape(refresh)) throw invalidSession();
        var result = transactions.execute(status -> {
            var candidate = sessions.refreshByHash(digest(refresh));
            if (candidate.isEmpty()) return invalidAttempt();
            var sessionLookup = sessions.session(candidate.get().sessionId(), false);
            if (sessionLookup.isEmpty()) return invalidAttempt();
            // Consistent account -> session -> token locking, also used for revocation.
            var user = users.find(sessionLookup.get().userId(), true);
            var session = sessions.session(candidate.get().sessionId(), true);
            var token = sessions.lockRefresh(candidate.get().id());
            if (user.isEmpty() || session.isEmpty() || token.isEmpty()) return invalidAttempt();
            var now = clock.instant();
            if (!user.get().active() || session.get().revokedAt() != null || !session.get().expiresAt().isAfter(now)) return invalidAttempt();
            if (token.get().consumedAt() != null) {
                sessions.revokeSession(session.get().id(), now);
                audit.record(user.get().id(), "AUTH_SESSION", session.get().id(), "REFRESH_REPLAY_REVOKED", null);
                return Attempt.<LoginResult>failure(HttpStatus.UNAUTHORIZED, "REFRESH_REUSED", "La sesión debe iniciarse nuevamente");
            }
            if (!token.get().expiresAt().isAfter(now)) return invalidAttempt();
            var replacement = ids.newId();
            var value = randomToken();
            sessions.createRefresh(replacement, session.get().id(), digest(value), now, session.get().expiresAt());
            sessions.consume(token.get().id(), replacement, now);
            audit.record(user.get().id(), "AUTH_SESSION", session.get().id(), "REFRESH_ROTATED", null);
            return Attempt.success(response(user.get(), session.get().id(), value, session.get().expiresAt()));
        });
        // Throw only after replay revocation/throttle has durably committed.
        return result.require();
    }

    @Transactional
    public void logout(String refresh) {
        var token = validRefreshShape(refresh) ? sessions.refreshByHash(digest(refresh)) : Optional.<AuthRepository.Refresh>empty();
        Optional<AuthRepository.Session> lookup = token.flatMap(value -> sessions.session(value.sessionId(), false));
        if (lookup.isEmpty()) {
            var authentication = SecurityContextHolder.getContext().getAuthentication();
            if (authentication != null && authentication.getPrincipal() instanceof AccessActor actor) {
                lookup = sessions.session(actor.sessionId(), false).filter(value -> value.userId().equals(actor.userId()));
            }
        }
        if (lookup.isEmpty()) return;
        var user = users.find(lookup.get().userId(), true);
        var session = sessions.session(lookup.get().id(), true);
        if (user.isPresent() && session.isPresent() && session.get().revokedAt() == null) {
            sessions.revokeSession(session.get().id(), clock.instant());
            audit.record(user.get().id(), "AUTH_SESSION", session.get().id(), "LOGOUT", null);
        }
    }

    @Transactional(readOnly = true)
    public UserSummary me() {
        return users.find(actors.require().userId(), false).filter(UserRepository.Account::active)
                .orElseThrow(AuthService::invalidSession).summary();
    }

    @Transactional
    public void changePassword(String currentPassword, String newPassword) {
        var actor = actors.require();
        var user = users.find(actor.userId(), true).filter(UserRepository.Account::active).orElseThrow(AuthService::invalidSession);
        if (currentPassword.getBytes(StandardCharsets.UTF_8).length > 72 || !passwords.matches(currentPassword, user.passwordHash())) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "La contraseña actual no es válida");
        }
        UserService.validatePassword(newPassword);
        users.password(user.id(), passwords.encode(newPassword), clock.instant());
        sessions.revokeUser(user.id(), clock.instant());
        audit.record(user.id(), "USUARIO", user.id(), "PASSWORD_CHANGED", user.version() + 1);
    }

    private LoginResult response(UserRepository.Account user, UUID sessionId, String refresh, Instant expiry) {
        var token = tokens.issue(user, sessionId, expiry);
        return new LoginResult(new AuthResponse(token.value(), "Bearer", token.expiresIn(), user.summary()), refresh, expiry);
    }

    private String randomToken() {
        var bytes = new byte[32]; random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
    private static boolean validRefreshShape(String value) { return value != null && value.matches("[A-Za-z0-9_-]{43}"); }
    private static String digest(String value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); }
        catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException("SHA-256 no está disponible", impossible); }
    }
    private static ApiException invalidSession() { return new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_SESSION", "La sesión no es válida"); }
    private static Attempt<LoginResult> invalidAttempt() { return Attempt.failure(HttpStatus.UNAUTHORIZED, "INVALID_SESSION", "La sesión no es válida"); }

    public record AuthResponse(String accessToken, String tokenType, long expiresIn, UserSummary usuario) {
        @Override public String toString() { return "AuthResponse[credentials redacted]"; }
    }
    public record LoginResult(AuthResponse response, String refresh, Instant refreshExpiresAt) {
        @Override public String toString() { return "LoginResult[credentials redacted]"; }
    }
    private record Attempt<T>(T value, HttpStatus status, String code, String message) {
        static <T> Attempt<T> success(T value) { return new Attempt<>(value, null, null, null); }
        static <T> Attempt<T> failure(HttpStatus status, String code, String message) { return new Attempt<>(null, status, code, message); }
        T require() { if (status != null) throw new ApiException(status, code, message); return value; }
    }
}
