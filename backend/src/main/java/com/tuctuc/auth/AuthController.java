package com.tuctuc.auth;

import com.tuctuc.common.security.UserSummary;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Clock;
import java.time.Duration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth")
@ConditionalOnWebApplication
public class AuthController {
    public static final String REFRESH_COOKIE = "tuctuc_refresh";
    private final AuthService service;
    private final AuthSecurityProperties properties;
    private final CsrfTokenRepository csrf;
    private final Clock clock;
    public AuthController(AuthService service, AuthSecurityProperties properties, CsrfTokenRepository csrf, Clock clock) {
        this.service = service; this.properties = properties; this.csrf = csrf; this.clock = clock;
    }

    @GetMapping("/csrf")
    public ResponseEntity<CsrfResponse> csrf(CsrfToken token) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new CsrfResponse(token.getToken(), token.getHeaderName()));
    }

    @PostMapping("/login")
    public ResponseEntity<AuthService.AuthResponse> login(@Valid @RequestBody LoginRequest body,
                                                         HttpServletRequest request, HttpServletResponse response) {
        var result = service.login(body.identificador(), body.password(), request.getRemoteAddr());
        csrf.saveToken(null, request, response);
        return authenticated(result);
    }

    @PostMapping("/refresh")
    public ResponseEntity<AuthService.AuthResponse> refresh(@CookieValue(name = REFRESH_COOKIE, required = false) String refresh,
                                                           HttpServletRequest request, HttpServletResponse response) {
        var result = service.refresh(refresh);
        csrf.saveToken(null, request, response);
        return authenticated(result);
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@CookieValue(name = REFRESH_COOKIE, required = false) String refresh,
                                       HttpServletRequest request, HttpServletResponse response) {
        service.logout(refresh);
        csrf.saveToken(null, request, response);
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore())
                .header(HttpHeaders.SET_COOKIE, cookie("", Duration.ZERO)).build();
    }

    @GetMapping("/me")
    public ResponseEntity<UserSummary> me() { return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.me()); }

    @PutMapping("/change-password")
    public ResponseEntity<Void> changePassword(@Valid @RequestBody ChangePassword body,
                                              HttpServletRequest request, HttpServletResponse response) {
        service.changePassword(body.passwordActual(), body.passwordNueva());
        csrf.saveToken(null, request, response);
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore())
                .header(HttpHeaders.SET_COOKIE, cookie("", Duration.ZERO)).build();
    }

    private ResponseEntity<AuthService.AuthResponse> authenticated(AuthService.LoginResult result) {
        var duration = Duration.between(clock.instant(), result.refreshExpiresAt());
        if (duration.isNegative()) duration = Duration.ZERO;
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .header(HttpHeaders.SET_COOKIE, cookie(result.refresh(), duration)).body(result.response());
    }
    private String cookie(String value, Duration age) {
        return ResponseCookie.from(REFRESH_COOKIE, value).httpOnly(true).secure(properties.isCookieSecure())
                .sameSite("Strict").path("/api/v1/auth").maxAge(age).build().toString();
    }
    public record CsrfResponse(String token, String headerName) { }
    public record LoginRequest(@NotBlank(message = "El usuario o correo es obligatorio") @Size(max = 254, message = "Máximo 254 caracteres") String identificador,
                               @NotBlank(message = "La contraseña es obligatoria") @Size(max = 256, message = "La contraseña supera el límite permitido") String password) {
        @Override public String toString() { return "LoginRequest[credentials redacted]"; }
    }
    public record ChangePassword(@NotBlank(message = "La contraseña actual es obligatoria") @Size(max = 72, message = "La contraseña supera el límite permitido") String passwordActual,
                                 @NotBlank(message = "La contraseña nueva es obligatoria") @Size(max = 72, message = "La contraseña supera el límite permitido") String passwordNueva) {
        @Override public String toString() { return "ChangePassword[credentials redacted]"; }
    }
}
