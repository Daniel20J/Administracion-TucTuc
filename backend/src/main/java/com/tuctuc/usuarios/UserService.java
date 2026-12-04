package com.tuctuc.usuarios;

import com.tuctuc.auth.AuthRepository;
import com.tuctuc.common.api.ApiException;
import com.tuctuc.common.api.PageResponse;
import com.tuctuc.common.audit.AuditWriter;
import com.tuctuc.common.ids.UuidGenerator;
import com.tuctuc.common.security.*;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {
    private final UserRepository users;
    private final AuthRepository sessions;
    private final CurrentActor actors;
    private final PasswordEncoder passwords;
    private final UuidGenerator ids;
    private final AuditWriter audit;
    private final Clock clock;

    public UserService(UserRepository users, AuthRepository sessions, CurrentActor actors, PasswordEncoder passwords,
                       UuidGenerator ids, AuditWriter audit, Clock clock) {
        this.users = users; this.sessions = sessions; this.actors = actors; this.passwords = passwords;
        this.ids = ids; this.audit = audit; this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PageResponse<UserSummary> list(String q, Role role, Boolean active, int page, int size) {
        actors.requireAdmin();
        if (page < 0 || size < 1 || size > 100 || (q != null && q.length() > 100)) {
            throw badInput("La paginación o búsqueda no es válida");
        }
        var pattern = "%" + (q == null ? "" : q.trim()) + "%";
        return PageResponse.of(users.list(pattern, role, active, page, size), page, size, users.count(pattern, role, active));
    }

    @Transactional(readOnly = true)
    public UserSummary get(UUID id) {
        actors.requireAdmin();
        return required(id, false).summary();
    }

    @Transactional
    public UserSummary create(String username, String email, String password, Role role) {
        var actor = actors.requireAdmin();
        users.lockAdministration();
        requireLiveAdmin(actor.userId());
        validateIdentity(username, email);
        validatePassword(password);
        if (role == null) throw badInput("El rol es obligatorio");
        var id = ids.newId();
        users.insert(id, username, email, passwords.encode(password), role, clock.instant());
        audit.record(actor.userId(), "USUARIO", id, "USER_CREATED", 0L);
        return required(id, false).summary();
    }

    @Transactional
    public UserSummary update(UUID id, String username, String email, long version) {
        var actor = actors.requireAdmin();
        users.lockAdministration();
        requireLiveAdmin(actor.userId());
        validateIdentity(username, email);
        var user = required(id, true);
        requireVersion(user.version(), version);
        if (users.update(id, username, email, version, clock.instant()) != 1) throw conflict();
        audit.record(actor.userId(), "USUARIO", id, "USER_UPDATED", version + 1);
        return required(id, false).summary();
    }

    @Transactional
    public UserSummary active(UUID id, boolean active, long version) {
        var actor = actors.requireAdmin();
        users.lockAdministration();
        requireLiveAdmin(actor.userId());
        var user = required(id, true);
        requireVersion(user.version(), version);
        if (user.active() == active) return user.summary();
        if (!active && user.role() == Role.ADMIN && users.activeAdmins() <= 1) {
            throw new ApiException(HttpStatus.CONFLICT, "LAST_ADMIN", "Debe conservarse un administrador activo");
        }
        if (users.setActive(id, active, version, clock.instant()) != 1) throw conflict();
        sessions.revokeUser(id, clock.instant());
        audit.record(actor.userId(), "USUARIO", id, active ? "USER_ENABLED" : "USER_DISABLED", version + 1);
        return required(id, false).summary();
    }

    @Transactional
    public void deactivate(UUID id) {
        var actor = actors.requireAdmin();
        // The caller may already hold the pilot row; do not acquire an admin-wide lock after it.
        var user = required(id, true);
        if (user.role() != Role.PILOTO) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "USER_ROLE_MISMATCH", "La baja de piloto requiere un usuario PILOTO");
        }
        if (!user.active()) { sessions.revokeUser(id, clock.instant()); return; }
        users.setActive(id, false, user.version(), clock.instant());
        sessions.revokeUser(id, clock.instant());
        audit.record(actor.userId(), "USUARIO", id, "USER_DISABLED", user.version() + 1);
    }

    private void requireLiveAdmin(UUID id) {
        var actor = required(id, true);
        if (!actor.active() || actor.role() != Role.ADMIN) {
            throw new ApiException(HttpStatus.FORBIDDEN, "ACCESS_DENIED", "Acceso denegado");
        }
    }

    private UserRepository.Account required(UUID id, boolean lock) {
        return users.find(id, lock).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Usuario no encontrado"));
    }

    public static void validateIdentity(String username, String email) {
        if (username == null || !UserRepository.normalize(username).matches("[a-z0-9._-]{3,80}")
                || email == null || email.length() > 254 || !email.trim().matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")) {
            throw badInput("El usuario o correo no es válido");
        }
    }

    public static void validatePassword(String value) {
        var bytes = value == null ? 0 : value.getBytes(StandardCharsets.UTF_8).length;
        var characters = value == null ? 0 : value.codePointCount(0, value.length());
        if (characters < 12 || bytes > 72 || value.isBlank()) {
            throw badInput("La contraseña debe tener al menos 12 caracteres y como máximo 72 bytes UTF-8");
        }
    }

    private static void requireVersion(long actual, long requested) { if (actual != requested || requested < 0) throw conflict(); }
    private static ApiException conflict() { return new ApiException(HttpStatus.CONFLICT, "VERSION_CONFLICT", "El usuario cambió; actualiza los datos"); }
    private static ApiException badInput(String message) { return new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", message); }
}
