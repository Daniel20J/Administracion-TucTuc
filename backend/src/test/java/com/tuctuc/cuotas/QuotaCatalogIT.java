package com.tuctuc.cuotas;

import com.tuctuc.common.api.ApiException;
import com.tuctuc.common.ids.UuidGenerator;
import com.tuctuc.common.security.AccessActor;
import com.tuctuc.common.security.Role;
import com.tuctuc.cuotas.catalogos.QuotaCatalogDtos;
import com.tuctuc.cuotas.catalogos.QuotaCatalogService;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Real PostgreSQL/Flyway and MVC filters; identities exist only in the isolated test database. */
@Testcontainers
@SpringBootTest(properties = {"tuctuc.security.jwt-secret=RjJfVGVzdF9LZXlfT25seV9Ob3RfUHJvZHVjdGlvbl9fMTIzNDU2Nzg5MA==", "tuctuc.security.cookie-secure=false"})
@AutoConfigureMockMvc
@Import(QuotaCatalogIT.TestTime.class)
class QuotaCatalogIT {
    @Container static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");
    @DynamicPropertySource static void database(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        properties.add("spring.datasource.username", POSTGRES::getUsername);
        properties.add("spring.datasource.password", POSTGRES::getPassword);
    }
    @TestConfiguration static class TestTime {
        // UTC date is December3, but the Guatemala business date is December2.
        @Bean @Primary Clock catalogClock() { return Clock.fixed(Instant.parse("2026-12-03T03:00:00Z"), ZoneOffset.UTC); }
    }
    @Autowired JdbcTemplate jdbc;
    @Autowired UuidGenerator ids;
    @Autowired QuotaCatalogService service;
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 2);
    private AccessActor admin, owner, otherOwner, pilot;
    private UUID line, foreignLine;

    @BeforeEach void prepare() {
        admin = actor(Role.ADMIN); owner = actor(Role.PROPIETARIO); otherOwner = actor(Role.PROPIETARIO); pilot = actor(Role.PILOTO);
        line = line(owner); foreignLine = line(otherOwner);
        UUID pilotId = ids.newId();
        jdbc.update("INSERT INTO tuctuc.piloto(id,usuario_id,nombre,licencia,fecha_ingreso) VALUES (?,?,?,?,?)", pilotId, pilot.userId(), "Piloto catálogo", "LIC-CAT", TODAY);
        jdbc.update("INSERT INTO tuctuc.asignacion_piloto(id,piloto_id,linea_id,desde,motivo,registrado_por) VALUES (?,?,?,CURRENT_TIMESTAMP,?,?)",
                ids.newId(), pilotId, line, "Asignación de prueba", admin.userId());
        act(admin);
    }
    @AfterEach void clearIdentity() { SecurityContextHolder.clearContext(); }

    @Test void ownerCreatesSevenDaysPilotReadsOnlyOwnLineAndCannotWrite() throws Exception {
        var request = scheme(TODAY.plusDays(1), null, null, null);
        mvc.perform(post(path(line)).with(authentication(auth(owner))).with(csrf()).header("Idempotency-Key", ids.newId())
                        .contentType("application/json").content(json.writeValueAsString(request)))
                .andExpect(status().isCreated()).andExpect(header().exists("Location"))
                .andExpect(jsonPath("dias.length()").value(7)).andExpect(jsonPath("dias[0].monto").value("110.00"))
                .andExpect(jsonPath("dias[6].monto").value("0.00"));
        mvc.perform(get(path(line)).with(authentication(auth(pilot)))).andExpect(status().isOk()).andExpect(jsonPath("length()").value(1));
        mvc.perform(get(path(foreignLine)).with(authentication(auth(pilot)))).andExpect(status().isNotFound());
        mvc.perform(get(path(line)).with(authentication(auth(otherOwner)))).andExpect(status().isNotFound());
        mvc.perform(post(path(line)).with(authentication(auth(pilot))).with(csrf()).header("Idempotency-Key", ids.newId())
                .contentType("application/json").content(json.writeValueAsString(request))).andExpect(status().isForbidden());
        mvc.perform(get(path(line)).with(authentication(auth(admin)))).andExpect(status().isOk());
    }

    @Test void serviceRejectsMissingDuplicateDaysAndInexactAmountsBeforePersisting() {
        var valid = scheme(TODAY.plusDays(1), null, null, null);
        assertThrows(ApiException.class, () -> service.createScheme(line, ids.newId(), new QuotaCatalogDtos.CreateScheme(valid.vigenteDesde(), null, valid.dias().subList(0, 6), null, null)));
        var duplicate = new ArrayList<>(valid.dias()); duplicate.set(6, duplicate.get(0));
        assertThrows(ApiException.class, () -> service.createScheme(line, ids.newId(), new QuotaCatalogDtos.CreateScheme(valid.vigenteDesde(), null, duplicate, null, null)));
        for (String invalid : List.of("-1.00", "110.001", "10000000000.00", "NaN")) {
            var days = new ArrayList<>(valid.dias()); days.set(0, new QuotaCatalogDtos.SchemeDay(1, invalid));
            assertThrows(ApiException.class, () -> service.createScheme(line, ids.newId(), new QuotaCatalogDtos.CreateScheme(valid.vigenteDesde(), null, days, null, null)));
        }
        assertTrue(service.schemes(line).isEmpty());
    }

    @Test void listingSeveralSchemesKeepsNewestFirstAndEachSchemesSevenDaysInIsoOrder() {
        var created = new ArrayList<QuotaCatalogDtos.Scheme>();
        for (int index = 1; index <= 3; index++) {
            var days = new ArrayList<QuotaCatalogDtos.SchemeDay>();
            // Write in reverse weekday order so the response must apply ISO ordering.
            for (int day = 7; day >= 1; day--) days.add(new QuotaCatalogDtos.SchemeDay(day, (index * 100 + day) + ".00"));
            LocalDate from = TODAY.plusDays(1 + (index - 1) * 7);
            created.add(service.createScheme(line, ids.newId(), new QuotaCatalogDtos.CreateScheme(from, from.plusDays(6), days, null, null)));
        }
        var listed = service.schemes(line);
        assertEquals(List.of(created.get(2).id(), created.get(1).id(), created.get(0).id()), listed.stream().map(QuotaCatalogDtos.Scheme::id).toList());
        for (int index = 0; index < listed.size(); index++) {
            var result = listed.get(index);
            assertEquals(line, result.lineaId()); assertEquals(7, result.dias().size());
            int amountBase = (3 - index) * 100;
            for (int day = 1; day <= 7; day++) {
                assertEquals(day, result.dias().get(day - 1).diaSemana());
                assertEquals((amountBase + day) + ".00", result.dias().get(day - 1).monto());
            }
        }
    }

    @Test void businessDateIsGuatemalaAndPastOrTodayCannotCreateDebt() {
        for (LocalDate day : List.of(TODAY.minusDays(1), TODAY)) {
            UUID operation = ids.newId();
            assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ApiException.class, () -> service.createScheme(line, operation, scheme(day, null, null, null))).status());
            assertEquals(0, receipt(operation));
        }
        assertEquals(TODAY.plusDays(1), service.createScheme(line, ids.newId(), scheme(TODAY.plusDays(1), null, null, null)).vigenteDesde());
    }

    @Test void replacementClosesInclusivePreviousRangeWithoutChangingAmountsAndRejectsStaleVersion() {
        var first = service.createScheme(line, ids.newId(), scheme(TODAY.plusDays(1), null, null, null));
        var replacement = service.createScheme(line, ids.newId(), scheme(TODAY.plusDays(4), null, first.id(), first.version()));
        var closed = service.schemes(line).stream().filter(item -> item.id().equals(first.id())).findFirst().orElseThrow();
        assertEquals(TODAY.plusDays(3), closed.vigenteHasta()); assertEquals(1, closed.version());
        assertEquals("110.00", closed.dias().get(0).monto()); assertNull(replacement.vigenteHasta());
        assertEquals(HttpStatus.CONFLICT, assertThrows(ApiException.class, () -> service.createScheme(line, ids.newId(), scheme(TODAY.plusDays(5), null, first.id(), 0L))).status());
    }

    @Test void replacementOverlapRollsBackClosureInsertAuditAndReceiptTogether() {
        var first = service.createScheme(line, ids.newId(), scheme(TODAY.plusDays(1), TODAY.plusDays(6), null, null));
        service.createScheme(line, ids.newId(), scheme(TODAY.plusDays(7), null, null, null));
        long auditBefore = jdbc.queryForObject("SELECT count(*) FROM tuctuc.audit_log WHERE entity_type='cuota_esquema' AND entity_id=?", Long.class, first.id());
        UUID operation = ids.newId();
        assertThrows(DataIntegrityViolationException.class, () -> service.createScheme(line, operation, scheme(TODAY.plusDays(4), null, first.id(), 0L)));
        var unchanged = service.schemes(line).stream().filter(item -> item.id().equals(first.id())).findFirst().orElseThrow();
        assertEquals(first.vigenteHasta(), unchanged.vigenteHasta()); assertEquals(first.version(), unchanged.version());
        assertEquals(2, service.schemes(line).size()); assertEquals(0, receipt(operation));
        assertEquals(auditBefore, jdbc.queryForObject("SELECT count(*) FROM tuctuc.audit_log WHERE entity_type='cuota_esquema' AND entity_id=?", Long.class, first.id()));
    }

    @Test void identicalRequestReplaysOnceChangedHashConflictsAndInactiveActorCannotReplay() {
        act(owner); UUID operation = ids.newId(); var request = scheme(TODAY.plusDays(1), null, null, null);
        var created = service.createScheme(line, operation, request);
        assertEquals(created.id(), service.createScheme(line, operation, request).id());
        assertEquals(1, service.schemes(line).size());
        assertEquals("IDEMPOTENCY_KEY_REUSED", assertThrows(ApiException.class, () -> service.createScheme(line, operation, scheme(TODAY.plusDays(2), null, null, null))).code());
        jdbc.update("UPDATE tuctuc.usuario SET activo=false,updated_at=CURRENT_TIMESTAMP,version=version+1 WHERE id=?", owner.userId());
        assertEquals("USER_ROLE_MISMATCH", assertThrows(ApiException.class, () -> service.createScheme(line, operation, request)).code());
    }

    @Test void motivesAreAdminWrittenVersionedIdempotentAndCaseInsensitive() {
        UUID operation = ids.newId();
        var request = new QuotaCatalogDtos.CreateReason("Taller " + ids.newId(), true, false);
        var created = service.createReason(operation, request);
        assertEquals(created.id(), service.createReason(operation, request).id());
        UUID update = ids.newId(); var changed = new QuotaCatalogDtos.UpdateReason(created.nombre(), false, true, 0L);
        assertEquals(1, service.updateReason(created.id(), update, changed).version());
        assertEquals(1, service.updateReason(created.id(), update, changed).version());
        assertEquals(HttpStatus.CONFLICT, assertThrows(ApiException.class, () -> service.updateReason(created.id(), ids.newId(), changed)).status());
        UUID duplicate = ids.newId();
        assertThrows(DataIntegrityViolationException.class, () -> service.createReason(duplicate, new QuotaCatalogDtos.CreateReason(created.nombre().toUpperCase(), true, true)));
        assertEquals(0, receipt(duplicate));
        var disabled = service.activateReason(created.id(), ids.newId(), new QuotaCatalogDtos.ActivateReason(false, 1L));
        assertFalse(disabled.activo()); assertEquals(2, disabled.version());
        act(owner); assertEquals(1, service.reasons(created.nombre(), false, 0, 20).totalElements());
        assertThrows(ApiException.class, () -> service.createReason(ids.newId(), request));
        act(pilot); assertEquals(HttpStatus.FORBIDDEN, assertThrows(ApiException.class, () -> service.reasons(null, null, 0, 20)).status());
    }

    @Test void reasonMvcHonorsRolesCsrfAndClosedInputDtos() throws Exception {
        var request = new QuotaCatalogDtos.CreateReason("No entrega " + ids.newId(), false, true);
        mvc.perform(post("/api/v1/motivos-no-entrega").with(authentication(auth(admin))).header("Idempotency-Key", ids.newId())
                .contentType("application/json").content(json.writeValueAsString(request))).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/motivos-no-entrega").with(authentication(auth(owner))).with(csrf()).header("Idempotency-Key", ids.newId())
                .contentType("application/json").content(json.writeValueAsString(request))).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/motivos-no-entrega").with(authentication(auth(owner)))).andExpect(status().isOk());
        mvc.perform(get("/api/v1/motivos-no-entrega").with(authentication(auth(pilot)))).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/motivos-no-entrega").with(authentication(auth(admin))).with(csrf()).header("Idempotency-Key", ids.newId())
                .contentType("application/json").content("{\"nombre\":\"Motivo\",\"exonera\":true,\"cuentaDiaTrabajado\":false,\"actorId\":\"" + admin.userId() + "\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test void concurrentOverlappingSchemesCannotBothCommit() throws Exception {
        var ready = new CountDownLatch(2); var start = new CountDownLatch(1);
        try (var workers = Executors.newFixedThreadPool(2)) {
            var tasks = new ArrayList<java.util.concurrent.Future<Boolean>>();
            for (int index = 0; index < 2; index++) tasks.add(workers.submit(() -> {
                act(admin); ready.countDown();
                try {
                    assertTrue(start.await(10, TimeUnit.SECONDS));
                    service.createScheme(line, ids.newId(), scheme(TODAY.plusDays(1), null, null, null)); return true;
                } catch (DataIntegrityViolationException expected) { return false; }
                finally { SecurityContextHolder.clearContext(); }
            }));
            assertTrue(ready.await(10, TimeUnit.SECONDS)); start.countDown();
            int committed = 0; for (var task : tasks) if (task.get(20, TimeUnit.SECONDS)) committed++;
            assertEquals(1, committed); assertEquals(1, service.schemes(line).size());
        }
    }

    @Test void exemptionSelectorFiltersTheWholeCatalogOnTheServer() throws Exception {
        var prefix = "Filtro " + ids.newId();
        var exemption = service.createReason(ids.newId(), new QuotaCatalogDtos.CreateReason(prefix + " exonera", true, false));
        var note = service.createReason(ids.newId(), new QuotaCatalogDtos.CreateReason(prefix + " nota", false, true));
        var disabled = service.createReason(ids.newId(), new QuotaCatalogDtos.CreateReason(prefix + " inactivo", true, false));
        service.activateReason(disabled.id(), ids.newId(), new QuotaCatalogDtos.ActivateReason(false, disabled.version()));
        mvc.perform(get("/api/v1/motivos-no-entrega").with(authentication(auth(owner)))
                        .param("q", prefix).param("activo", "true").param("exonera", "true"))
                .andExpect(status().isOk()).andExpect(jsonPath("totalElements").value(1))
                .andExpect(jsonPath("items[0].id").value(exemption.id().toString()));
        mvc.perform(get("/api/v1/motivos-no-entrega").with(authentication(auth(owner)))
                        .param("q", prefix).param("activo", "true").param("exonera", "false"))
                .andExpect(status().isOk()).andExpect(jsonPath("totalElements").value(1))
                .andExpect(jsonPath("items[0].id").value(note.id().toString()));
    }

    private AccessActor actor(Role role) {
        UUID id = ids.newId(); String name = "catalog." + id;
        jdbc.update("INSERT INTO tuctuc.usuario(id,username,email,password_hash,rol) VALUES (?,?,?,?,?)", id, name, name + "@example.test", "isolated-test-no-login", role.name());
        return new AccessActor(id, ids.newId(), role);
    }
    private UUID line(AccessActor account) {
        UUID ownerId = ids.newId(); jdbc.update("INSERT INTO tuctuc.propietario(id,usuario_id,nombre) VALUES (?,?,?)", ownerId, account.userId(), "Propietario catálogo");
        UUID id = ids.newId(); jdbc.update("INSERT INTO tuctuc.linea(id,numero,propietario_id) VALUES (?,?,?)", id, ("CAT-" + id.toString().replace("-", "").substring(8)).toUpperCase(java.util.Locale.ROOT), ownerId); return id;
    }
    private static UsernamePasswordAuthenticationToken auth(AccessActor actor) {
        return new UsernamePasswordAuthenticationToken(actor, "test-only", List.of(new SimpleGrantedAuthority("ROLE_" + actor.role().name())));
    }
    private static void act(AccessActor actor) { SecurityContextHolder.getContext().setAuthentication(auth(actor)); }
    private int receipt(UUID operation) { return jdbc.queryForObject("SELECT count(*) FROM tuctuc.idempotency_record WHERE operation_id=?", Integer.class, operation); }
    private static String path(UUID line) { return "/api/v1/lineas/" + line + "/esquemas-cuota"; }
    private static QuotaCatalogDtos.CreateScheme scheme(LocalDate from, LocalDate until, UUID replaces, Long version) {
        var days = new ArrayList<QuotaCatalogDtos.SchemeDay>();
        for (int day = 1; day <= 7; day++) days.add(new QuotaCatalogDtos.SchemeDay(day, day <= 5 ? "110.00" : "0.00"));
        return new QuotaCatalogDtos.CreateScheme(from, until, days, replaces, version);
    }
}
