package com.tuctuc.cuotas;

import com.tuctuc.common.api.ApiException;
import com.tuctuc.common.ids.UuidGenerator;
import com.tuctuc.common.security.AccessActor;
import com.tuctuc.common.security.Role;
import com.tuctuc.cuotas.consulta.QuotaQueries;
import com.tuctuc.cuotas.generacion.QuotaGenerationDay;
import com.tuctuc.cuotas.generacion.QuotaGenerationService;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Real database and MVC security; callers are test-authenticated, never production seed accounts. */
@Testcontainers
@SpringBootTest(properties = {"tuctuc.security.jwt-secret=RjJfVGVzdF9LZXlfT25seV9Ob3RfUHJvZHVjdGlvbl9fMTIzNDU2Nzg5MA==",
        "tuctuc.security.cookie-secure=false", "tuctuc.quotas.scheduler-enabled=false"})
@AutoConfigureMockMvc
@Import(QuotaGenerationIT.TestTime.class)
class QuotaReadSecurityIT {
    @Container static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");
    @DynamicPropertySource static void database(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        properties.add("spring.datasource.username", POSTGRES::getUsername);
        properties.add("spring.datasource.password", POSTGRES::getPassword);
    }
    @Autowired JdbcTemplate jdbc;
    @Autowired UuidGenerator ids;
    @Autowired QuotaQueries queries;
    @Autowired QuotaGenerationService generation;
    @Autowired MutableQuotaClock clock;
    @Autowired MockMvc mvc;
    @Autowired PlatformTransactionManager transactions;
    QuotaGenerationFixture own, foreign;

    @BeforeEach void prepare() {
        var base = QuotaGenerationFixture.nextBase(jdbc);
        own = new QuotaGenerationFixture(jdbc, ids, base); foreign = new QuotaGenerationFixture(jdbc, ids, base);
        clock.set(QuotaGenerationDay.cutoff(base.plusDays(2)).plusSeconds(3600)); QuotaGenerationFixture.act(own.admin);
    }
    @AfterEach void clearIdentity() { SecurityContextHolder.clearContext(); }

    @Test void calendarsPendingAndFleetAreScopedAndPilotCannotReadAnotherLine() {
        generation.recover(366); QuotaGenerationFixture.act(own.owner);
        var calendar = queries.calendar(own.line, YearMonth.from(own.base).toString());
        assertEquals("330.00", calendar.resumen().saldoPendiente());
        assertEquals(3, queries.pending(null, null, 0, 100).totalElements());
        assertEquals(List.of(own.line), queries.fleet(null, null, 0, 100).items().stream().map(row -> row.lineaId()).toList());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ApiException.class, () -> queries.calendar(foreign.line, null)).status());
        QuotaGenerationFixture.act(own.pilotActor);
        assertEquals(3, queries.pending(own.line, own.pilot, 0, 20).totalElements());
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ApiException.class, () -> queries.fleet(null, null, 0, 20)).status());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ApiException.class, () -> queries.requireDto(quota(foreign.line, foreign.base))).status());
    }

    @Test void newPilotCannotSeePreviousPilotsDebtIdsNamesOrReasonsInTheirCalendar() {
        var replacementActor = own.actor(Role.PILOTO); UUID replacement = own.pilotProfile(replacementActor.userId(), "Pedro privado");
        var change = own.base.atTime(10, 0).atZone(QuotaGenerationDay.GUATEMALA).toInstant();
        jdbc.update("UPDATE tuctuc.asignacion_piloto SET hasta=? WHERE id=?", Timestamp.from(change), own.pilotAssignment);
        jdbc.update("INSERT INTO tuctuc.asignacion_piloto(id,piloto_id,linea_id,desde,motivo,registrado_por) VALUES (?,?,?,?,?,?)",
                ids.newId(), replacement, own.line, Timestamp.from(change), "Reasignación", own.admin.userId());
        generation.recover(366); QuotaGenerationFixture.act(replacementActor);
        var calendar = queries.calendar(own.line, YearMonth.from(own.base).toString());
        var hidden = calendar.dias().stream().filter(day -> day.fecha().equals(own.base)).findFirst().orElseThrow();
        assertEquals("SIN_CUOTA", hidden.estado()); assertNull(hidden.cuotaId()); assertNull(hidden.pilotoId());
        assertNull(hidden.pilotoNombre()); assertNull(hidden.motivo()); assertEquals("0.00", hidden.saldo());
        assertEquals("220.00", calendar.resumen().saldoPendiente());
        assertEquals(List.of(replacement), queries.responsible(own.line, null, 0, 100).items().stream().map(row -> row.id()).toList());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ApiException.class, () -> queries.requireDto(quota(own.line, own.base))).status());
        QuotaGenerationFixture.act(own.owner);
        var names = queries.responsible(own.line, null, 0, 100).items();
        assertTrue(names.stream().anyMatch(row -> row.id().equals(own.pilot) && row.nombre().equals("Carlos generación")));
        assertTrue(names.stream().anyMatch(row -> row.id().equals(replacement) && row.nombre().equals("Pedro privado")));
        QuotaGenerationFixture.act(own.pilotActor);
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ApiException.class, () -> queries.calendar(own.line, null)).status());
    }

    @Test void defaultMonthAndBusinessDateComeFromServerClockAndReadsNeverGenerate() {
        long before = jdbc.queryForObject("SELECT count(*) FROM tuctuc.cuota_diaria", Long.class);
        long auditBefore = jdbc.queryForObject("SELECT count(*) FROM tuctuc.audit_log", Long.class);
        var calendar = queries.calendar(own.line, null);
        assertEquals(LocalDate.ofInstant(clock.instant(), QuotaGenerationDay.GUATEMALA), calendar.fechaActual());
        assertEquals(YearMonth.from(calendar.fechaActual()).toString(), calendar.mes());
        assertTrue(calendar.dias().stream().allMatch(day -> day.estado().equals("SIN_CUOTA") && day.cuotaId() == null));
        String future = YearMonth.from(calendar.fechaActual()).plusMonths(1).toString();
        assertTrue(queries.calendar(own.line, future).dias().stream().allMatch(day -> day.estado().equals("SIN_CUOTA")));
        assertEquals(before, jdbc.queryForObject("SELECT count(*) FROM tuctuc.cuota_diaria", Long.class));
        assertEquals(auditBefore, jdbc.queryForObject("SELECT count(*) FROM tuctuc.audit_log", Long.class));
    }

    @Test void historyIsPaginatedKeepsRevertedApplicationsAndNeverExposesForeignRecords() {
        generation.recover(366); UUID quota = quota(own.line, own.base);
        UUID reverted = application(quota); application(quota); application(quota);
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            jdbc.update("UPDATE tuctuc.pago_cuota SET estado='REVERTIDO',revertido_por=?,motivo_reversion=?,revertido_en=?,version=version+1,updated_at=CURRENT_TIMESTAMP WHERE id=?",
                    own.admin.userId(), "Corrección explícita", Timestamp.from(clock.instant()), reverted);
            jdbc.update("UPDATE tuctuc.cuota_diaria SET monto_pagado=monto_pagado-5,version=version+1,updated_at=CURRENT_TIMESTAMP WHERE id=?", quota);
        });
        QuotaGenerationFixture.act(own.pilotActor);
        var first = queries.applications(quota, 0, 2); var second = queries.applications(quota, 1, 2);
        assertEquals(3, first.totalElements()); assertEquals(2, first.items().size()); assertEquals(1, second.items().size());
        var all = new java.util.ArrayList<>(first.items()); all.addAll(second.items());
        assertEquals(1, all.stream().filter(row -> row.estadoPago().equals("REVERTIDO")).count());
        assertTrue(all.stream().allMatch(row -> row.fechaPago().equals(own.base) && row.metodo().equals("EFECTIVO") && row.monto().equals("5.00")));
        assertEquals("10.00", queries.requireDto(quota).montoPagado());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ApiException.class, () -> queries.applications(quota(foreign.line, foreign.base), 0, 20)).status());
    }

    @Test void mvcEnforcesAnonymousRolesForeignIdsAndAClosedDetailPayload() throws Exception {
        generation.recover(366); UUID ownQuota = quota(own.line, own.base), foreignQuota = quota(foreign.line, foreign.base);
        mvc.perform(get("/api/v1/cuotas/" + ownQuota).with(anonymous())).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/cuotas/" + ownQuota).with(authentication(auth(own.pilotActor))))
                .andExpect(status().isOk()).andExpect(jsonPath("pilotoNombre").value("Carlos generación"))
                .andExpect(jsonPath("montoExigible").value("110.00")).andExpect(jsonPath("aplicaciones").doesNotExist());
        mvc.perform(get("/api/v1/cuotas/" + foreignQuota).with(authentication(auth(own.owner))))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/cuotas/flota").with(authentication(auth(own.pilotActor))))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/cuotas/responsables").param("lineaId", foreign.line.toString()).with(authentication(auth(own.pilotActor))))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/cuotas/generar").with(authentication(auth(own.pilotActor))).with(csrf())
                .header("Idempotency-Key", ids.newId()).contentType("application/json").content("{\"hasta\":\"" + own.base + "\"}"))
                .andExpect(status().isForbidden());
    }

    @Test void historyAndResponsiblePaginationAndMalformedMonthsAreBounded() throws Exception {
        generation.recover(366);
        mvc.perform(get("/api/v1/cuotas/calendario").param("lineaId", own.line.toString()).param("mes", "2026-99")
                .with(authentication(auth(own.owner)))).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/cuotas/" + quota(own.line, own.base) + "/aplicaciones").param("size", "101")
                .with(authentication(auth(own.owner)))).andExpect(status().isBadRequest());
        QuotaGenerationFixture.act(own.owner);
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ApiException.class, () -> queries.responsible(own.line, "x".repeat(101), 0, 20)).status());
        QuotaGenerationFixture.act(own.owner);
        assertEquals(1, queries.responsible(own.line, "Carlos", 0, 1).items().size());
        assertEquals(0, queries.responsible(own.line, "No existe", 0, 20).totalElements());
    }

    private UUID quota(UUID line, LocalDate date) {
        return jdbc.queryForObject("SELECT id FROM tuctuc.cuota_diaria WHERE linea_id=? AND fecha=?", UUID.class, line, date);
    }
    private UUID application(UUID quota) {
        UUID payment = ids.newId();
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            jdbc.update("INSERT INTO tuctuc.pago_cuota(id,linea_id,piloto_id,fecha_pago,monto_recibido,monto_sin_aplicar,metodo,recibido_por) VALUES (?,?,?,?,5,0,'EFECTIVO',?)",
                    payment, own.line, own.pilot, own.base, own.admin.userId());
            jdbc.update("INSERT INTO tuctuc.pago_cuota_aplicacion(id,pago_id,cuota_id,monto,origen,aplicado_por,aplicado_en,fecha_aplicacion,operation_id) VALUES (?,?,?,5,'PAGO',?,?,?,?)",
                    ids.newId(), payment, quota, own.admin.userId(), Timestamp.from(clock.instant()), own.base, ids.newId());
            jdbc.update("UPDATE tuctuc.cuota_diaria SET monto_pagado=monto_pagado+5,estado='PARCIAL',version=version+1,updated_at=CURRENT_TIMESTAMP WHERE id=?", quota);
        });
        return payment;
    }
    private static UsernamePasswordAuthenticationToken auth(AccessActor actor) {
        return new UsernamePasswordAuthenticationToken(actor, "test-only", List.of(new SimpleGrantedAuthority("ROLE_" + actor.role())));
    }
}
