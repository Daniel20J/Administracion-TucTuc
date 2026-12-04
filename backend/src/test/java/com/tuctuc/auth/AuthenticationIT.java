package com.tuctuc.auth;

import com.tuctuc.common.ids.UuidGenerator;
import com.tuctuc.common.security.Role;
import com.tuctuc.usuarios.UserRepository;
import jakarta.servlet.http.Cookie;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Testcontainers
@SpringBootTest(properties = "tuctuc.security.cookie-secure=false")
@AutoConfigureMockMvc
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AuthenticationIT {
    @Container static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");
    private static final String TEST_SECRET = secret();
    private static final String PASSWORD = "Only-for-integration-tests-27!";
    private static final String ADMIN_USERNAME = "security.admin";

    @DynamicPropertySource static void properties(DynamicPropertyRegistry registry) {
        // PER_CLASS requires the Spring context before Testcontainers' BeforeAll.
        // Start here before Spring resolves the mapped datasource port.
        if (!POSTGRES.isRunning()) POSTGRES.start();
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("tuctuc.security.jwt-secret", () -> TEST_SECRET);
    }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired BootstrapAdminService bootstrap;
    @Autowired UserRepository users;
    @Autowired PasswordEncoder passwords;
    @Autowired UuidGenerator ids;
    @Autowired JdbcTemplate jdbc;
    @Autowired JwtEncoder encoder;
    @Autowired JwtDecoder decoder;
    @Autowired AuthSecurityProperties properties;

    @BeforeAll void administrator() { bootstrap.bootstrap(ADMIN_USERNAME, "security.admin@example.test", PASSWORD); }

    @Test void loginUsesBcryptPrivateCookieAndMinimalAccountProjection() throws Exception {
        var login = login(ADMIN_USERNAME, PASSWORD);
        mvc.perform(get("/api/v1/auth/me").header("Authorization", bearer(login.access())))
                .andExpect(status().isOk()).andExpect(jsonPath("rol").value("ADMIN"))
                .andExpect(jsonPath("passwordHash").doesNotExist()).andExpect(jsonPath("tokenVersion").doesNotExist());
        var stored = users.forLogin(ADMIN_USERNAME).orElseThrow();
        assertTrue(stored.passwordHash().startsWith("$2"));
        assertNotEquals(PASSWORD, stored.passwordHash());
        assertTrue(login.setCookie().contains("HttpOnly"));
        assertTrue(login.setCookie().contains("SameSite=Strict"));
        assertTrue(login.setCookie().contains("Path=/api/v1/auth"));
        assertEquals("Bearer", login.body().path("tokenType").asText());
        assertEquals(600, login.body().path("expiresIn").asInt());
    }

    @Test void invalidLoginIsGenericAndThrottleIsDurable() throws Exception {
        var identity = "unknown." + UUID.randomUUID().toString().substring(0, 8);
        for (int i = 0; i < 5; i++) {
            var csrf = csrf();
            mvc.perform(post("/api/v1/auth/login").cookie(csrf.cookie()).header(csrf.header(), csrf.value())
                            .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("identificador", identity, "password", PASSWORD))))
                    .andExpect(status().isUnauthorized()).andExpect(jsonPath("codigo").value("INVALID_CREDENTIALS"));
        }
        var csrf = csrf();
        mvc.perform(post("/api/v1/auth/login").cookie(csrf.cookie()).header(csrf.header(), csrf.value())
                        .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("identificador", identity, "password", PASSWORD))))
                .andExpect(status().isTooManyRequests()).andExpect(jsonPath("codigo").value("LOGIN_RATE_LIMIT"));
        assertTrue(jdbc.queryForObject("SELECT count(*) FROM tuctuc.login_throttle WHERE attempts=6", Long.class) > 0);
    }

    @Test void everyUnsafeAuthenticationRouteStillRequiresCsrf() throws Exception {
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("identificador", ADMIN_USERNAME, "password", PASSWORD))))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/auth/refresh")).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/auth/logout")).andExpect(status().isForbidden());
        var admin = login(ADMIN_USERNAME, PASSWORD);
        // A real Bearer token must not trigger Resource Server's default CSRF exemption.
        mvc.perform(post("/api/v1/usuarios").header("Authorization", bearer(admin.access()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("username", "no.csrf", "email", "no.csrf@example.test", "password", PASSWORD, "rol", "PILOTO"))))
                .andExpect(status().isForbidden());
    }

    @Test void refreshRotationReplayRevokesEvenTheNewestAccessToken() throws Exception {
        var user = fixture(Role.PILOTO);
        var first = login(user, PASSWORD);
        var csrf = csrf();
        var rotated = mvc.perform(post("/api/v1/auth/refresh").cookie(csrf.cookie(), first.refresh())
                        .header(csrf.header(), csrf.value())).andExpect(status().isOk()).andReturn();
        var second = session(rotated);
        assertNotEquals(first.refresh().getValue(), second.refresh().getValue());
        mvc.perform(get("/api/v1/auth/me").header("Authorization", bearer(second.access()))).andExpect(status().isOk());
        csrf = csrf();
        mvc.perform(post("/api/v1/auth/refresh").cookie(csrf.cookie(), first.refresh()).header(csrf.header(), csrf.value()))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("codigo").value("REFRESH_REUSED"));
        mvc.perform(get("/api/v1/auth/me").header("Authorization", bearer(second.access()))).andExpect(status().isUnauthorized());
        assertEquals(2L, jdbc.queryForObject("SELECT count(*) FROM tuctuc.auth_refresh_token WHERE session_id=?", Long.class,
                UUID.fromString(decoder.decode(first.access()).getClaimAsString("sid"))));
    }

    @Test void deactivationRevokesAccessAndRefreshWithoutWaitingForJwtExpiry() throws Exception {
        var username = fixture(Role.PILOTO);
        var login = login(username, PASSWORD);
        var admin = login(ADMIN_USERNAME, PASSWORD);
        var id = login.body().path("usuario").path("id").asText();
        var csrf = csrf();
        mvc.perform(patch("/api/v1/usuarios/" + id + "/activo").cookie(csrf.cookie()).header(csrf.header(), csrf.value())
                        .header("Authorization", bearer(admin.access())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"activo\":false,\"version\":0}"))
                .andExpect(status().isOk()).andExpect(jsonPath("activo").value(false));
        mvc.perform(get("/api/v1/auth/me").header("Authorization", bearer(login.access()))).andExpect(status().isUnauthorized());
        csrf = csrf();
        mvc.perform(post("/api/v1/auth/refresh").cookie(csrf.cookie(), login.refresh()).header(csrf.header(), csrf.value()))
                .andExpect(status().isUnauthorized());
    }

    @Test void passwordChangeInvalidatesEverySessionAndRequiresTheOldPassword() throws Exception {
        var username = fixture(Role.PROPIETARIO);
        var first = login(username, PASSWORD);
        var second = login(username, PASSWORD);
        var csrf = csrf();
        mvc.perform(put("/api/v1/auth/change-password").cookie(csrf.cookie()).header(csrf.header(), csrf.value())
                        .header("Authorization", bearer(first.access())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("passwordActual", PASSWORD, "passwordNueva", "Changed-only-in-tests-45!"))))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/auth/me").header("Authorization", bearer(first.access()))).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/auth/me").header("Authorization", bearer(second.access()))).andExpect(status().isUnauthorized());
        assertNotNull(login(username, "Changed-only-in-tests-45!").access());
    }

    @Test void logoutRevokesCookieSessionAndBearerFallback() throws Exception {
        var username = fixture(Role.PILOTO);
        var login = login(username, PASSWORD);
        var csrf = csrf();
        mvc.perform(post("/api/v1/auth/logout").cookie(csrf.cookie(), login.refresh()).header(csrf.header(), csrf.value()))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/auth/me").header("Authorization", bearer(login.access()))).andExpect(status().isUnauthorized());
        login = login(username, PASSWORD);
        csrf = csrf();
        mvc.perform(post("/api/v1/auth/logout").cookie(csrf.cookie()).header(csrf.header(), csrf.value())
                        .header("Authorization", bearer(login.access()))).andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/auth/me").header("Authorization", bearer(login.access()))).andExpect(status().isUnauthorized());
    }

    @Test void rejectsBadSignaturesExpiredTokensAndForbiddenRoles() throws Exception {
        var user = login(fixture(Role.PILOTO), PASSWORD);
        var token = user.access();
        int signature = token.lastIndexOf('.') + 1;
        var tampered = token.substring(0, signature) + (token.charAt(signature) == 'A' ? 'B' : 'A') + token.substring(signature + 1);
        mvc.perform(get("/api/v1/auth/me").header("Authorization", bearer(tampered))).andExpect(status().isUnauthorized());
        var decoded = decoder.decode(token);
        var claims = JwtClaimsSet.builder().issuer(properties.getIssuer()).audience(List.of(properties.getAudience()))
                .subject(decoded.getSubject()).issuedAt(Instant.now().minusSeconds(7200)).expiresAt(Instant.now().minusSeconds(3600))
                .claim("sid", decoded.getClaimAsString("sid")).claim("tv", 0L).build();
        var expired = encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
        mvc.perform(get("/api/v1/auth/me").header("Authorization", bearer(expired))).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/usuarios").header("Authorization", bearer(token))).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/creditos").header("Authorization", bearer(token))).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/openapi").header("Authorization", bearer(token))).andExpect(status().isForbidden());
    }

    @Test void userCreationIsAdminOnlyAndLastAdminCannotBeDisabled() throws Exception {
        var admin = login(ADMIN_USERNAME, PASSWORD);
        var csrf = csrf();
        var username = "created." + UUID.randomUUID().toString().substring(0, 8);
        var created = mvc.perform(post("/api/v1/usuarios").cookie(csrf.cookie()).header(csrf.header(), csrf.value())
                        .header("Authorization", bearer(admin.access())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("username", username, "email", username + "@example.test", "password", PASSWORD, "rol", "PILOTO"))))
                .andExpect(status().isCreated()).andExpect(jsonPath("rol").value("PILOTO"))
                .andExpect(jsonPath("password").doesNotExist()).andExpect(jsonPath("passwordHash").doesNotExist()).andReturn();
        assertNotNull(created.getResponse().getHeader("Location"));
        csrf = csrf();
        var adminId = admin.body().path("usuario").path("id").asText();
        mvc.perform(patch("/api/v1/usuarios/" + adminId + "/activo").cookie(csrf.cookie()).header(csrf.header(), csrf.value())
                        .header("Authorization", bearer(admin.access())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"activo\":false,\"version\":0}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("codigo").value("LAST_ADMIN"));
    }

    private String fixture(Role role) {
        var username = "fixture." + UUID.randomUUID().toString().substring(0, 8);
        users.insert(ids.newId(), username, username + "@example.test", passwords.encode(PASSWORD), role, Instant.now());
        return username;
    }
    private Session login(String identifier, String password) throws Exception {
        var csrf = csrf();
        return session(mvc.perform(post("/api/v1/auth/login").cookie(csrf.cookie()).header(csrf.header(), csrf.value())
                        .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("identificador", identifier, "password", password))))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store")).andReturn());
    }
    private Session session(MvcResult result) throws Exception {
        var body = mapper.readTree(result.getResponse().getContentAsString());
        var cookie = result.getResponse().getHeaders("Set-Cookie").stream().filter(value -> value.startsWith(AuthController.REFRESH_COOKIE + "=")).findFirst().orElseThrow();
        var value = cookie.substring(cookie.indexOf('=') + 1, cookie.indexOf(';'));
        return new Session(body.path("accessToken").asText(), new Cookie(AuthController.REFRESH_COOKIE, value), cookie, body);
    }
    private Csrf csrf() throws Exception {
        var result = mvc.perform(get("/api/v1/auth/csrf")).andExpect(status().isOk()).andReturn();
        var body = mapper.readTree(result.getResponse().getContentAsString());
        var cookie = result.getResponse().getCookie("XSRF-TOKEN");
        assertNotNull(cookie);
        return new Csrf(cookie, body.path("headerName").asText(), body.path("token").asText());
    }
    private String json(Object value) { return mapper.writeValueAsString(value); }
    private static String bearer(String value) { return "Bearer " + value; }
    private static String secret() { var value = new byte[32]; new SecureRandom().nextBytes(value); return Base64.getEncoder().encodeToString(value); }
    private record Csrf(Cookie cookie, String header, String value) { }
    private record Session(String access, Cookie refresh, String setCookie, JsonNode body) { }
}
