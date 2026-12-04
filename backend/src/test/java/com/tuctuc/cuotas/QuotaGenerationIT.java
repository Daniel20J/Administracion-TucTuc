package com.tuctuc.cuotas;

import com.tuctuc.common.api.ApiException;
import com.tuctuc.common.ids.UuidGenerator;
import com.tuctuc.common.security.AccessActor;
import com.tuctuc.common.security.Role;
import com.tuctuc.cuotas.generacion.QuotaGenerationDay;
import com.tuctuc.cuotas.generacion.QuotaGenerationDtos;
import com.tuctuc.cuotas.generacion.QuotaGenerationService;
import java.sql.Timestamp;
import java.sql.DriverManager;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import static org.junit.jupiter.api.Assertions.*;

/** Real migration, historical eligibility, transaction, recovery and multi-instance exclusion tests. */
@Testcontainers
@SpringBootTest(properties = {"tuctuc.security.jwt-secret=RjJfVGVzdF9LZXlfT25seV9Ob3RfUHJvZHVjdGlvbl9fMTIzNDU2Nzg5MA==",
        "tuctuc.security.cookie-secure=false", "tuctuc.quotas.scheduler-enabled=false"})
@Import(QuotaGenerationIT.TestTime.class)
class QuotaGenerationIT {
    @Container static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");
    @DynamicPropertySource static void database(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        properties.add("spring.datasource.username", POSTGRES::getUsername);
        properties.add("spring.datasource.password", POSTGRES::getPassword);
    }
    @TestConfiguration static class TestTime {
        @Bean @Primary MutableQuotaClock quotaTestClock() { return new MutableQuotaClock(); }
    }
    @Autowired JdbcTemplate jdbc;
    @Autowired UuidGenerator ids;
    @Autowired QuotaGenerationService service;
    @Autowired QuotaGenerationDay days;
    @Autowired MutableQuotaClock clock;
    QuotaGenerationFixture fixture;

    @BeforeEach void prepare() {
        fixture = new QuotaGenerationFixture(jdbc, ids, QuotaGenerationFixture.nextBase(jdbc));
        clock.set(QuotaGenerationDay.cutoff(fixture.base.plusDays(2)).plusSeconds(3600));
        QuotaGenerationFixture.act(fixture.admin);
    }
    @AfterEach void clearIdentity() { SecurityContextHolder.clearContext(); }

    @Test void generatesHistoricalContextAndKeepsOneQuotaPerDateOnRecovery() {
        int processed = service.recover(366);
        assertTrue(processed >= 3);
        assertEquals(3, fixture.count());
        var stored = jdbc.queryForList("SELECT piloto_id,tuc_tuc_id,monto_esperado,monto_exigible FROM tuctuc.cuota_diaria WHERE linea_id=?", fixture.line);
        for (var row : stored) {
            assertEquals(fixture.pilot, row.get("piloto_id")); assertEquals(fixture.vehicle, row.get("tuc_tuc_id"));
            assertEquals("110.00", row.get("monto_esperado").toString()); assertEquals(row.get("monto_esperado"), row.get("monto_exigible"));
        }
        assertEquals(0, service.recover(366)); assertEquals(3, fixture.count());
        assertEquals(fixture.base.plusDays(2), last());
        assertEquals(3, jdbc.queryForObject("SELECT count(*) FROM tuctuc.audit_log a JOIN tuctuc.cuota_diaria q ON q.id=a.entity_id WHERE q.linea_id=? AND a.action='DAILY_QUOTA_GENERATED' AND a.origin='SYSTEM' AND a.actor_id IS NULL", Integer.class, fixture.line));
    }

    @Test void zeroAmountAndSundayAdvanceWatermarkEvenWithoutAnyQuota() {
        jdbc.update("UPDATE tuctuc.cuota_esquema_dia SET monto=0 WHERE esquema_id=?", fixture.scheme);
        int processed = service.recover(366);
        assertTrue(processed > 0); assertEquals(0, fixture.count()); assertEquals(fixture.base.plusDays(2), last());
        int executions = jdbc.queryForObject("SELECT count(*) FROM tuctuc.cuota_generacion_ejecucion WHERE estado='EXITO'", Integer.class);
        assertEquals(0, service.recover(366));
        assertEquals(executions, jdbc.queryForObject("SELECT count(*) FROM tuctuc.cuota_generacion_ejecucion WHERE estado='EXITO'", Integer.class));
    }

    @Test void cutoffAtFiveMinutesIsInclusiveAndFutureDatesCannotBeForced() {
        clock.set(QuotaGenerationDay.cutoff(fixture.base).minusNanos(1));
        assertEquals(fixture.base.minusDays(1), days.latestDate());
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ApiException.class,
                () -> service.generate(ids.newId(), new QuotaGenerationDtos.Request(fixture.base))).status());
        assertEquals(0, fixture.count());
        clock.set(QuotaGenerationDay.cutoff(fixture.base));
        service.recover(366); assertEquals(1, fixture.count()); assertEquals(fixture.base, last());
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ApiException.class,
                () -> service.generate(ids.newId(), new QuotaGenerationDtos.Request(fixture.base.plusDays(1)))).status());
    }

    @Test void middayInactivationDoesNotCancelMorningQuotaButStopsTomorrow() {
        Instant noon = fixture.base.atTime(12, 0).atZone(QuotaGenerationDay.GUATEMALA).toInstant();
        jdbc.update("UPDATE tuctuc.tuc_tuc_activacion_historial SET hasta=? WHERE tuc_tuc_id=? AND hasta IS NULL", Timestamp.from(noon), fixture.vehicle);
        jdbc.update("INSERT INTO tuctuc.tuc_tuc_activacion_historial(id,tuc_tuc_id,activo,desde,motivo,registrado_por) VALUES (?,?,false,?,?,?)",
                ids.newId(), fixture.vehicle, Timestamp.from(noon), "Inactivo a mediodía", fixture.admin.userId());
        jdbc.update("UPDATE tuctuc.tuc_tuc SET activo=false WHERE id=?", fixture.vehicle);
        service.recover(366);
        assertEquals(1, fixture.count()); assertEquals(fixture.base, jdbc.queryForObject("SELECT fecha FROM tuctuc.cuota_diaria WHERE linea_id=?", LocalDate.class, fixture.line));
    }

    @Test void replacementAtTenKeepsCarlosTodayAndPedroTomorrow() {
        UUID replacement = fixture.newPilot("Pedro");
        Instant changed = fixture.base.atTime(10, 0).atZone(QuotaGenerationDay.GUATEMALA).toInstant();
        jdbc.update("UPDATE tuctuc.asignacion_piloto SET hasta=? WHERE id=?", Timestamp.from(changed), fixture.pilotAssignment);
        jdbc.update("INSERT INTO tuctuc.asignacion_piloto(id,piloto_id,linea_id,desde,motivo,registrado_por) VALUES (?,?,?,?,?,?)",
                ids.newId(), replacement, fixture.line, Timestamp.from(changed), "Reemplazo diez", fixture.admin.userId());
        service.recover(366);
        assertEquals(fixture.pilot, jdbc.queryForObject("SELECT piloto_id FROM tuctuc.cuota_diaria WHERE linea_id=? AND fecha=?", UUID.class, fixture.line, fixture.base));
        assertEquals(2, jdbc.queryForObject("SELECT count(*) FROM tuctuc.cuota_diaria WHERE linea_id=? AND piloto_id=?", Integer.class, fixture.line, replacement));
    }

    @Test void activeFlagTodayCannotFillUnknownUserActivityAtTheCutoff() {
        UUID lateUser = ids.newId();
        String suffix = ids.newId().toString().replace("-", "");
        String function = "test_future_activity_" + suffix, trigger = "zz_future_activity_" + suffix;
        Instant begins = QuotaGenerationDay.cutoff(fixture.base.plusDays(1));
        jdbc.execute("CREATE FUNCTION tuctuc." + function + "() RETURNS trigger LANGUAGE plpgsql AS $test$ BEGIN IF NEW.usuario_id='" + lateUser
                + "'::uuid THEN NEW.desde='" + begins + "'::timestamptz; END IF; RETURN NEW; END; $test$");
        UUID latePilot;
        try {
            // Scoped disposable-schema fixture models a real unknown interval; production guards remain enabled.
            jdbc.execute("CREATE TRIGGER " + trigger + " BEFORE INSERT ON tuctuc.usuario_estado_historial FOR EACH ROW EXECUTE FUNCTION tuctuc." + function + "()");
            fixture.user(lateUser, Role.PILOTO); latePilot = fixture.pilotProfile(lateUser, "Cobertura tardía");
        } finally {
            jdbc.execute("DROP TRIGGER IF EXISTS " + trigger + " ON tuctuc.usuario_estado_historial");
            jdbc.execute("DROP FUNCTION tuctuc." + function + "()");
        }
        jdbc.update("UPDATE tuctuc.asignacion_piloto SET hasta=? WHERE id=?", Timestamp.from(QuotaGenerationDay.cutoff(fixture.base).minusSeconds(60)), fixture.pilotAssignment);
        jdbc.update("INSERT INTO tuctuc.asignacion_piloto(id,piloto_id,linea_id,desde,motivo,registrado_por) VALUES (?,?,?,?,?,?)",
                ids.newId(), latePilot, fixture.line, Timestamp.from(QuotaGenerationDay.cutoff(fixture.base).minusSeconds(60)), "Historial incompleto", fixture.admin.userId());
        service.recover(366);
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM tuctuc.cuota_diaria WHERE linea_id=? AND fecha=?", Integer.class, fixture.line, fixture.base));
        assertTrue(jdbc.queryForObject("SELECT no_evaluables FROM tuctuc.cuota_generacion_ejecucion WHERE fecha=? AND estado='EXITO'", Integer.class, fixture.base) > 0);
        assertEquals(2, fixture.count());
    }

    @Test void twoGeneratorsCannotDuplicateDatesOrDailyObligations() throws Exception {
        var ready = new CountDownLatch(2); var start = new CountDownLatch(1);
        try (var workers = Executors.newFixedThreadPool(2)) {
            var first = workers.submit(() -> { ready.countDown(); assertTrue(start.await(10, TimeUnit.SECONDS)); return service.recover(366); });
            var second = workers.submit(() -> { ready.countDown(); assertTrue(start.await(10, TimeUnit.SECONDS)); return service.recover(366); });
            assertTrue(ready.await(10, TimeUnit.SECONDS)); start.countDown(); first.get(60, TimeUnit.SECONDS); second.get(60, TimeUnit.SECONDS);
        }
        assertEquals(3, fixture.count());
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM (SELECT fecha FROM tuctuc.cuota_generacion_ejecucion WHERE estado='EXITO' GROUP BY fecha HAVING count(*)>1) duplicate", Integer.class));
    }

    @Test void generationWaitsForPilotDeactivationAndReReadsTheCommittedPreCutoffHistory() throws Exception {
        try (var connection = DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
             var workers = Executors.newSingleThreadExecutor()) {
            connection.setAutoCommit(false);
            try {
                try (var update = connection.prepareStatement("UPDATE tuctuc.usuario SET activo=false,updated_at=CURRENT_TIMESTAMP WHERE id=?")) {
                    update.setObject(1, fixture.pilotActor.userId()); assertEquals(1, update.executeUpdate());
                }
                var started = new CountDownLatch(1);
                var generating = workers.submit(() -> { started.countDown(); return service.recover(366); });
                assertTrue(started.await(10, TimeUnit.SECONDS));
                boolean waitingOnUser = false;
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
                while (!waitingOnUser && !generating.isDone() && System.nanoTime() < deadline) {
                    waitingOnUser = Boolean.TRUE.equals(jdbc.queryForObject("""
                            SELECT EXISTS(SELECT 1 FROM pg_stat_activity WHERE datname=current_database()
                                AND wait_event_type='Lock' AND query LIKE '%FOR UPDATE OF u%')
                            """, Boolean.class));
                    if (!waitingOnUser) Thread.sleep(25);
                }
                assertTrue(waitingOnUser, "Generation must wait on the pilot account, not consume the old committed activity");
                assertFalse(generating.isDone()); assertEquals(0, fixture.count());
                connection.commit();
                generating.get(90, TimeUnit.SECONDS);
            } finally { connection.rollback(); }
        }
        assertEquals(0, fixture.count());
        var cut = Timestamp.from(QuotaGenerationDay.cutoff(fixture.base));
        assertFalse(Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT activo FROM tuctuc.usuario_estado_historial
                WHERE usuario_id=? AND desde<=? AND (hasta IS NULL OR hasta>?)
                """, Boolean.class, fixture.pilotActor.userId(), cut, cut)));
        assertEquals(fixture.base.plusDays(2), last());
        assertEquals(0, service.recover(366)); assertEquals(0, fixture.count());
    }

    @Test void schedulerFailureKeepsPreviousDateAndRecordsDurableErrorThenRecovers() {
        var failure = installFailure(fixture.base.plusDays(1));
        try { assertThrows(RuntimeException.class, () -> service.recover(366)); }
        finally { removeFailure(failure); }
        assertEquals(fixture.base, last()); assertEquals(1, fixture.count());
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM tuctuc.cuota_generacion_ejecucion WHERE fecha=? AND estado='FALLO' AND error_codigo ~ '^[A-Za-z][A-Za-z0-9_]{0,63}$'", Integer.class, fixture.base.plusDays(1)));
        assertEquals(2, service.recover(366)); assertEquals(3, fixture.count());
    }

    @Test void manualBatchRollsBackReceiptCursorAndQuotasAndItsRetryIsIdempotent() {
        LocalDate previous = last(); UUID operation = ids.newId(); var request = new QuotaGenerationDtos.Request(fixture.base.plusDays(2));
        var failure = installFailure(fixture.base.plusDays(1));
        try { assertThrows(RuntimeException.class, () -> service.generate(operation, request)); }
        finally { removeFailure(failure); }
        assertEquals(previous, last()); assertEquals(0, fixture.count());
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM tuctuc.idempotency_record WHERE actor_id=? AND operation_id=?", Integer.class, fixture.admin.userId(), operation));
        var result = service.generate(operation, request); var replay = service.generate(operation, request);
        assertEquals(result.id(), replay.id()); assertEquals(3, fixture.count());
        assertTrue(result.generadas() >= 3);
        assertEquals("IDEMPOTENCY_KEY_REUSED", assertThrows(ApiException.class, () -> service.generate(operation,
                new QuotaGenerationDtos.Request(fixture.base.plusDays(1)))).code());
    }

    @Test void deferredFirstDayFailureAtBatchCommitRollsEverythingBackAndReportsTheBatchUpperBound() {
        LocalDate previous = last(); UUID operation = ids.newId(); LocalDate until = fixture.base.plusDays(1);
        var request = new QuotaGenerationDtos.Request(until);
        int auditsBefore = successfulGenerationAuditCount();
        int executionsBefore = jdbc.queryForObject("SELECT count(*) FROM tuctuc.cuota_generacion_ejecucion WHERE estado='EXITO'", Integer.class);
        int batchesBefore = jdbc.queryForObject("SELECT count(*) FROM tuctuc.cuota_generacion_lote", Integer.class);
        var failure = installDeferredFailure(fixture.base);
        try { assertThrows(RuntimeException.class, () -> service.generate(operation, request)); }
        finally { removeFailure(failure); }
        assertEquals(previous, last()); assertEquals(0, fixture.count());
        assertEquals(auditsBefore, successfulGenerationAuditCount());
        assertEquals(executionsBefore, jdbc.queryForObject("SELECT count(*) FROM tuctuc.cuota_generacion_ejecucion WHERE estado='EXITO'", Integer.class));
        assertEquals(batchesBefore, jdbc.queryForObject("SELECT count(*) FROM tuctuc.cuota_generacion_lote", Integer.class));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM tuctuc.idempotency_record WHERE actor_id=? AND operation_id=?", Integer.class, fixture.admin.userId(), operation));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM tuctuc.cuota_generacion_ejecucion WHERE fecha=? AND estado='FALLO' AND error_codigo='MANUAL_BATCH_COMMIT_FAILURE'", Integer.class, until));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM tuctuc.cuota_generacion_ejecucion WHERE fecha=? AND error_codigo='MANUAL_BATCH_COMMIT_FAILURE'", Integer.class, fixture.base));
        var result = service.generate(operation, request);
        assertEquals(2, fixture.count()); assertEquals(until, last());
        assertEquals(result.id(), service.generate(operation, request).id());
    }

    @Test void deferredCommitFailureInOneDayJobKeepsItsActualDateAndPreviousCommittedProgress() {
        var failure = installDeferredFailure(fixture.base);
        try { assertThrows(RuntimeException.class, () -> service.recover(366)); }
        finally { removeFailure(failure); }
        assertEquals(fixture.base.minusDays(1), last()); assertEquals(0, fixture.count());
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM tuctuc.cuota_generacion_ejecucion WHERE fecha=? AND estado='FALLO' AND error_codigo NOT LIKE 'MANUAL_BATCH%'", Integer.class, fixture.base));
        assertEquals(3, service.recover(366)); assertEquals(3, fixture.count());
    }

    @Test void manualGenerationRejectsOtherRolesAndBeforeCoverageCreatesNoDebt() {
        QuotaGenerationFixture.act(fixture.owner);
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ApiException.class,
                () -> service.generate(ids.newId(), new QuotaGenerationDtos.Request(fixture.base.plusDays(2)))).status());
        QuotaGenerationFixture.act(fixture.admin);
        var coverage = jdbc.queryForObject("SELECT cobertura_desde FROM tuctuc.cuota_generacion_cursor", OffsetDateTime.class).toInstant();
        var before = QuotaGenerationDay.firstDate(coverage).minusDays(1);
        var result = service.generate(ids.newId(), new QuotaGenerationDtos.Request(before));
        assertEquals(0, result.fechasProcesadas()); assertNull(result.desde()); assertNull(result.ultimaFecha()); assertEquals(0, fixture.count());
    }

    private LocalDate last() { return jdbc.queryForObject("SELECT ultima_fecha FROM tuctuc.cuota_generacion_cursor", LocalDate.class); }
    private String[] installFailure(LocalDate date) {
        String suffix = ids.newId().toString().replace("-", ""), function = "test_quota_failure_" + suffix, trigger = "test_quota_failure_" + suffix;
        jdbc.execute("CREATE FUNCTION tuctuc." + function + "() RETURNS trigger LANGUAGE plpgsql AS $test$ BEGIN IF NEW.linea_id='" + fixture.line
                + "'::uuid AND NEW.fecha='" + date + "'::date THEN RAISE EXCEPTION 'test-only generation failure' USING ERRCODE='23514'; END IF; RETURN NEW; END; $test$");
        jdbc.execute("CREATE TRIGGER " + trigger + " BEFORE INSERT ON tuctuc.cuota_diaria FOR EACH ROW EXECUTE FUNCTION tuctuc." + function + "()");
        return new String[]{trigger, function};
    }
    private String[] installDeferredFailure(LocalDate date) {
        String suffix = ids.newId().toString().replace("-", ""), function = "test_deferred_quota_failure_" + suffix, trigger = "test_deferred_quota_failure_" + suffix;
        jdbc.execute("CREATE FUNCTION tuctuc." + function + "() RETURNS trigger LANGUAGE plpgsql AS $test$ BEGIN IF NEW.linea_id='" + fixture.line
                + "'::uuid AND NEW.fecha='" + date + "'::date THEN RAISE EXCEPTION 'test-only deferred generation failure' USING ERRCODE='23514'; END IF; RETURN NEW; END; $test$");
        jdbc.execute("CREATE CONSTRAINT TRIGGER " + trigger + " AFTER INSERT ON tuctuc.cuota_diaria DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION tuctuc." + function + "()");
        return new String[]{trigger, function};
    }
    private int successfulGenerationAuditCount() {
        return jdbc.queryForObject("SELECT count(*) FROM tuctuc.audit_log WHERE action IN ('DAILY_QUOTA_GENERATED','QUOTA_DAY_PROCESSED','QUOTA_RECOVERY_REQUESTED')", Integer.class);
    }
    private void removeFailure(String[] fixtureTrigger) {
        jdbc.execute("DROP TRIGGER IF EXISTS " + fixtureTrigger[0] + " ON tuctuc.cuota_diaria");
        jdbc.execute("DROP FUNCTION tuctuc." + fixtureTrigger[1] + "()");
    }
}

/** Shared isolated-test fixtures, never production seed data. */
final class QuotaGenerationFixture {
    final JdbcTemplate jdbc; final UuidGenerator ids; final LocalDate base;
    final AccessActor admin, owner, pilotActor;
    final UUID line, pilot, vehicle, scheme, pilotAssignment;
    QuotaGenerationFixture(JdbcTemplate jdbc, UuidGenerator ids, LocalDate base) {
        this.jdbc = jdbc; this.ids = ids; this.base = base;
        admin = actor(Role.ADMIN); owner = actor(Role.PROPIETARIO); pilotActor = actor(Role.PILOTO);
        UUID ownerProfile = ids.newId();
        jdbc.update("INSERT INTO tuctuc.propietario(id,usuario_id,nombre) VALUES (?,?,?)", ownerProfile, owner.userId(), "Propietario generación");
        line = ids.newId(); jdbc.update("INSERT INTO tuctuc.linea(id,numero,propietario_id) VALUES (?,?,?)", line, ("G-" + line.toString().substring(0, 20)).toUpperCase(Locale.ROOT), ownerProfile);
        pilot = pilotProfile(pilotActor.userId(), "Carlos generación"); vehicle = ids.newId();
        jdbc.update("INSERT INTO tuctuc.tuc_tuc(id,placa,marca,modelo,anio,color,propietario_id) VALUES (?,?,?,?,?,?,?)",
                vehicle, ("G" + vehicle.toString().replace("-", "").substring(0, 14)).toUpperCase(Locale.ROOT), "Bajaj", "RE", 2025, "Rojo", ownerProfile);
        Instant start = QuotaGenerationDay.cutoff(base.minusDays(1));
        pilotAssignment = ids.newId();
        jdbc.update("INSERT INTO tuctuc.asignacion_piloto(id,piloto_id,linea_id,desde,motivo,registrado_por) VALUES (?,?,?,?,?,?)",
                pilotAssignment, pilot, line, Timestamp.from(start), "Alta prueba", admin.userId());
        jdbc.update("INSERT INTO tuctuc.linea_tuc_tuc(id,linea_id,tuc_tuc_id,desde,motivo,registrado_por) VALUES (?,?,?,?,?,?)",
                ids.newId(), line, vehicle, Timestamp.from(start), "Alta prueba", admin.userId());
        jdbc.update("INSERT INTO tuctuc.tuc_tuc_activacion_historial(id,tuc_tuc_id,activo,desde,motivo,registrado_por) VALUES (?,?,true,?,?,?)",
                ids.newId(), vehicle, Timestamp.from(start), "ALTA", admin.userId());
        scheme = ids.newId();
        jdbc.update("INSERT INTO tuctuc.cuota_esquema(id,linea_id,vigente_desde,vigente_hasta,registrado_por) VALUES (?,?,?,?,?)",
                scheme, line, base, base.plusDays(2), admin.userId());
        for (int day = 1; day <= 7; day++) jdbc.update("INSERT INTO tuctuc.cuota_esquema_dia(esquema_id,dia_semana,monto) VALUES (?,?,110.00)", scheme, day);
    }
    AccessActor actor(Role role) { UUID id = ids.newId(); user(id, role); return new AccessActor(id, ids.newId(), role); }
    void user(UUID id, Role role) {
        String name = "g" + id.toString().replace("-", "");
        jdbc.update("INSERT INTO tuctuc.usuario(id,username,email,password_hash,rol) VALUES (?,?,?,?,?)", id, name, name + "@example.test", "fixture-not-a-login-secret", role.name());
    }
    UUID pilotProfile(UUID user, String name) {
        UUID id = ids.newId(); jdbc.update("INSERT INTO tuctuc.piloto(id,usuario_id,nombre,licencia,fecha_ingreso) VALUES (?,?,?,?,?)", id, user, name, "LIC-" + id.toString().substring(0, 8), base.minusDays(20)); return id;
    }
    UUID newPilot(String name) { return pilotProfile(actor(Role.PILOTO).userId(), name); }
    int count() { return jdbc.queryForObject("SELECT count(*) FROM tuctuc.cuota_diaria WHERE linea_id=?", Integer.class, line); }
    static LocalDate nextBase(JdbcTemplate jdbc) {
        LocalDate last = jdbc.queryForObject("SELECT ultima_fecha FROM tuctuc.cuota_generacion_cursor", LocalDate.class);
        var real = LocalDate.now(QuotaGenerationDay.GUATEMALA).plusDays(3);
        LocalDate previousScheme = jdbc.queryForObject("SELECT max(vigente_hasta) FROM tuctuc.cuota_esquema", LocalDate.class);
        LocalDate candidate = last != null && last.isAfter(real) ? last : real;
        if (previousScheme != null && previousScheme.isAfter(candidate)) candidate = previousScheme;
        candidate = candidate.plusDays(5);
        return java.time.YearMonth.from(candidate).equals(java.time.YearMonth.from(candidate.plusDays(2)))
                ? candidate : java.time.YearMonth.from(candidate).plusMonths(1).atDay(1);
    }
    static void act(AccessActor actor) {
        var authentication = new UsernamePasswordAuthenticationToken(actor, "test-only", List.of(new SimpleGrantedAuthority("ROLE_" + actor.role())));
        var context = SecurityContextHolder.createEmptyContext(); context.setAuthentication(authentication); SecurityContextHolder.setContext(context);
    }
}

final class MutableQuotaClock extends Clock {
    private final AtomicReference<Instant> instant;
    private final ZoneId zone;
    MutableQuotaClock() { this(new AtomicReference<>(Instant.now()), QuotaGenerationDay.GUATEMALA); }
    private MutableQuotaClock(AtomicReference<Instant> instant, ZoneId zone) { this.instant = instant; this.zone = zone; }
    void set(Instant value) { instant.set(value); }
    @Override public ZoneId getZone() { return zone; }
    @Override public Clock withZone(ZoneId value) { return new MutableQuotaClock(instant, value); }
    @Override public Instant instant() { return instant.get(); }
}
