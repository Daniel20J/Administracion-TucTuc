package com.tuctuc.cuotas;

import com.tuctuc.common.api.ApiException;
import com.tuctuc.common.ids.UuidGenerator;
import com.tuctuc.common.security.AccessActor;
import com.tuctuc.common.security.Role;
import com.tuctuc.cuotas.consulta.QuotaQueries;
import com.tuctuc.cuotas.operaciones.*;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.annotation.DirtiesContext;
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

class QuotaPaymentsIT extends QuotaLedgerTestSupport {
    @Test void threeQuotas110Payment250Leaves80AndKeepsActualPaymentDate() {
        var first=quota(own,today.minusDays(3));var second=quota(own,today.minusDays(2));var third=quota(own,today.minusDays(1));
        long before=jdbc.queryForObject("SELECT count(*) FROM tuctuc.pago_cuota",Long.class);
        var request=payment(own,"250.00",today);
        var preview=operations.simulate(request);
        assertEquals(List.of("110.00","110.00","30.00"),preview.aplicaciones().stream().map(QuotaOperationDtos.PreviewApplication::monto).toList());
        assertEquals(before,jdbc.queryForObject("SELECT count(*) FROM tuctuc.pago_cuota",Long.class));
        UUID operation=ids.newId();var paid=operations.pay(operation,request);
        assertEquals("Piloto ledger",paid.pilotoNombre());assertFalse(paid.numeroLinea().isBlank());
        assertEquals("250.00",paid.montoRecibido());assertEquals("250.00",paid.montoAplicado());assertEquals("0.00",paid.montoSinAplicar());
        assertEquals("ENTREGADA",queries.requireDto(first).estado());assertEquals("ENTREGADA",queries.requireDto(second).estado());
        assertEquals("PARCIAL",queries.requireDto(third).estado());assertEquals("80.00",queries.requireDto(third).saldo());assertEquals(today,queries.requireDto(first).fechaCubierta());
        assertEquals(paid.id(),operations.pay(operation,request).id());
        assertEquals(3,jdbc.queryForObject("SELECT count(*) FROM tuctuc.pago_cuota_aplicacion WHERE pago_id=?",Integer.class,paid.id()));
        assertEquals("IDEMPOTENCY_KEY_REUSED",assertThrows(ApiException.class,()->operations.pay(operation,payment(own,"251.00",today))).code());
    }
    @Test void explicitAdvanceAppliesSameSourceWithoutReceivingCashTwice() {
        UUID initial=quota(own,today.minusDays(2));var paid=operations.pay(ids.newId(),payment(own,"250.00",today));
        assertEquals("140.00",paid.montoSinAplicar());
        UUID target=quota(own,today.minusDays(1));assertEquals("110.00",queries.requireDto(target).saldo());
        UUID op=ids.newId();var request=new QuotaOperationDtos.Advance("100.00","ANTIGUEDAD",List.of(),"Aplicación manual",paid.version());
        var applied=operations.advance(paid.id(),op,request);assertEquals("40.00",applied.montoSinAplicar());assertEquals("10.00",queries.requireDto(target).saldo());
        assertEquals(applied.version(),operations.advance(paid.id(),op,request).version());
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM tuctuc.pago_cuota WHERE linea_id=?",Integer.class,own.line()));
        assertEquals("250.00",applied.montoRecibido());assertEquals("ENTREGADA",queries.requireDto(initial).estado());
        assertEquals(1,applied.aplicaciones().stream().filter(a->a.origen().equals("ANTICIPO")).count());
        assertThrows(ApiException.class,()->operations.advance(paid.id(),ids.newId(),new QuotaOperationDtos.Advance("40.00","ANTIGUEDAD",List.of(),null,applied.version())));
    }
    @Test void oldPaymentDoesNotCoverNewerDebtUntilExplicitAdvanceToday() {
        UUID debt=quota(own,today);
        var received=operations.pay(ids.newId(),payment(own,"110.00",today.minusDays(1)));
        assertEquals("0.00",received.montoAplicado());assertEquals("110.00",received.montoSinAplicar());assertNull(queries.requireDto(debt).fechaCubierta());
        var selection=new QuotaOperationDtos.Payment(own.line(),own.pilot(),today.minusDays(1),"10.00","EFECTIVO","SELECCION",List.of(debt),null);
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY,assertThrows(ApiException.class,()->operations.pay(ids.newId(),selection)).status());
        operations.advance(received.id(),ids.newId(),new QuotaOperationDtos.Advance("110.00","SELECCION",List.of(debt),null,0L));
        assertEquals(today,queries.requireDto(debt).fechaCubierta());
        assertEquals(today,jdbc.queryForObject("SELECT fecha_aplicacion FROM tuctuc.pago_cuota_aplicacion WHERE pago_id=?",LocalDate.class,received.id()));
    }
    @Test void selectionDoesNotSpillAndRejectsForeignPilotOrOwner() {
        UUID oldest=quota(own,today.minusDays(3));UUID selected=quota(own,today.minusDays(1));UUID foreignDebt=quota(foreign,today.minusDays(1));
        var request=new QuotaOperationDtos.Payment(own.line(),own.pilot(),today,"150.00","TRANSFERENCIA","SELECCION",List.of(selected),null);
        var paid=operations.pay(ids.newId(),request);assertEquals("40.00",paid.montoSinAplicar());assertEquals("110.00",queries.requireDto(oldest).saldo());
        assertThrows(ApiException.class,()->operations.pay(ids.newId(),new QuotaOperationDtos.Payment(own.line(),foreign.pilot(),today,"10.00","EFECTIVO","ANTIGUEDAD",List.of(),null)));
        assertThrows(ApiException.class,()->operations.pay(ids.newId(),new QuotaOperationDtos.Payment(own.line(),own.pilot(),today,"10.00","EFECTIVO","SELECCION",List.of(foreignDebt),null)));
        act(new AccessActor(foreign.ownerUser(),ids.newId(),Role.PROPIETARIO));
        assertEquals(HttpStatus.NOT_FOUND,assertThrows(ApiException.class,()->operations.pay(ids.newId(),payment(own,"10.00",today))).status());
    }
    @Test void reversalPreservesApplicationsAndRecomputesCoverageIncludingAdvance() {
        UUID first=quota(own,today.minusDays(3));var payment=operations.pay(ids.newId(),payment(own,"220.00",today));
        UUID second=quota(own,today.minusDays(2));var applied=operations.advance(payment.id(),ids.newId(),new QuotaOperationDtos.Advance("110.00","ANTIGUEDAD",List.of(),null,0L));
        UUID op=ids.newId();var request=new QuotaOperationDtos.Reverse("Corrección del recibo",applied.version());
        var reversed=operations.reverse(payment.id(),op,request);
        assertEquals("REVERTIDO",reversed.estado());assertEquals("0.00",reversed.montoAplicado());assertEquals("0.00",reversed.montoSinAplicar());assertEquals("220.00",reversed.montoRecibido());assertEquals(2,reversed.aplicaciones().size());
        for(UUID quota:List.of(first,second)){assertEquals("110.00",queries.requireDto(quota).saldo());assertNull(queries.requireDto(quota).fechaCubierta());}
        assertEquals(reversed.version(),operations.reverse(payment.id(),op,request).version());
        assertThrows(ApiException.class,()->operations.reverse(payment.id(),ids.newId(),new QuotaOperationDtos.Reverse("Otra reversión",reversed.version())));
        assertThrows(DataAccessException.class,()->jdbc.update("UPDATE tuctuc.pago_cuota SET monto_recibido=1 WHERE id=?",payment.id()));
    }
    @Test void failureAfterFirstApplicationRollsBackPaymentEffectsAuditAndReceipt() {
        quota(own,today.minusDays(3));UUID failQuota=quota(own,today.minusDays(2));UUID operation=ids.newId();
        long audits=jdbc.queryForObject("SELECT count(*) FROM tuctuc.audit_log WHERE actor_id=?",Long.class,admin.userId());
        String suffix=ids.newId().toString().replace("-","");String function="payment_fail_"+suffix,trigger="payment_fail_trigger_"+suffix;
        jdbc.execute("CREATE FUNCTION tuctuc."+function+"() RETURNS trigger LANGUAGE plpgsql AS $test$ BEGIN IF NEW.cuota_id='"+failQuota+"'::uuid THEN RAISE EXCEPTION 'test payment failure' USING ERRCODE='23514'; END IF; RETURN NEW; END;$test$");
        try{jdbc.execute("CREATE TRIGGER "+trigger+" BEFORE INSERT ON tuctuc.pago_cuota_aplicacion FOR EACH ROW EXECUTE FUNCTION tuctuc."+function+"()");
            assertThrows(DataAccessException.class,()->operations.pay(operation,payment(own,"220.00",today)));
        }finally{jdbc.execute("DROP TRIGGER IF EXISTS "+trigger+" ON tuctuc.pago_cuota_aplicacion");jdbc.execute("DROP FUNCTION tuctuc."+function+"()");}
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM tuctuc.pago_cuota WHERE linea_id=?",Integer.class,own.line()));assertEquals(0,receipt(operation));
        assertEquals(0,jdbc.queryForObject("SELECT sum(monto_pagado)::int FROM tuctuc.cuota_diaria WHERE linea_id=?",Integer.class,own.line()));
        assertEquals(audits,jdbc.queryForObject("SELECT count(*) FROM tuctuc.audit_log WHERE actor_id=?",Long.class,admin.userId()));
    }
    @Test void concurrentPaymentsNeverOverApplyAndKeepExcessAsAdvance()throws Exception {
        UUID debt=quota(own,today.minusDays(1));var ready=new CountDownLatch(2);var start=new CountDownLatch(1);
        try(var executor=Executors.newFixedThreadPool(2)){
            var tasks=new ArrayList<java.util.concurrent.Future<PaymentDto>>();
            for(int i=0;i<2;i++)tasks.add(executor.submit(()->{act(admin);ready.countDown();try{assertTrue(start.await(10,TimeUnit.SECONDS));return operations.pay(ids.newId(),payment(own,"100.00",today));}finally{SecurityContextHolder.clearContext();}}));
            assertTrue(ready.await(10,TimeUnit.SECONDS));start.countDown();for(var task:tasks)assertNotNull(task.get(30,TimeUnit.SECONDS));
        }
        assertEquals("110.00",queries.requireDto(debt).montoPagado());
        assertEquals(0,jdbc.queryForObject("SELECT sum(monto_recibido)-sum(monto_sin_aplicar)-110 FROM tuctuc.pago_cuota WHERE linea_id=?",java.math.BigDecimal.class,own.line()).signum());
    }
    @Test void pilotCannotWriteAndOwnerReadsOnlyOwnPaymentWithCsrfRequired()throws Exception {
        quota(own,today.minusDays(1));var paid=operations.pay(ids.newId(),payment(own,"110.00",today));
        var request=json.writeValueAsString(payment(own,"10.00",today));
        var pilotActor=new AccessActor(own.pilotUser(),ids.newId(),Role.PILOTO);
        mvc.perform(post("/api/v1/cuotas/pagos").with(authentication(auth(pilotActor))).with(csrf()).header("Idempotency-Key",ids.newId()).contentType("application/json").content(request)).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/cuotas/pagos").with(authentication(auth(admin))).header("Idempotency-Key",ids.newId()).contentType("application/json").content(request)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/cuotas/pagos/"+paid.id()).with(authentication(auth(pilotActor)))).andExpect(status().isOk());
        mvc.perform(get("/api/v1/cuotas/pagos/"+paid.id()).with(authentication(auth(new AccessActor(foreign.ownerUser(),ids.newId(),Role.PROPIETARIO))))).andExpect(status().isNotFound());
    }
}

@Testcontainers
@SpringBootTest(properties={"tuctuc.security.jwt-secret=UXVvdGFfTGVkZ2VyX0lUX05vdF9Qcm9kdWN0aW9uX0tleV8xMjM0NTY3ODk=","tuctuc.security.cookie-secure=false","tuctuc.quotas.scheduler-enabled=false"})
@AutoConfigureMockMvc
@DirtiesContext(classMode=DirtiesContext.ClassMode.AFTER_CLASS)
abstract class QuotaLedgerTestSupport {
    @Container static final PostgreSQLContainer POSTGRES=new PostgreSQLContainer("postgres:16-alpine");
    @DynamicPropertySource static void database(DynamicPropertyRegistry properties){properties.add("spring.datasource.url",POSTGRES::getJdbcUrl);properties.add("spring.datasource.username",POSTGRES::getUsername);properties.add("spring.datasource.password",POSTGRES::getPassword);}
    @Autowired JdbcTemplate jdbc;@Autowired UuidGenerator ids;@Autowired QuotaOperations operations;@Autowired QuotaQueries queries;@Autowired PaymentQueries payments;@Autowired MockMvc mvc;@Autowired ObjectMapper json;
    AccessActor admin;Fixture own,foreign;LocalDate today;
    @BeforeEach void fixture(){today=LocalDate.now(ZoneId.of("America/Guatemala"));admin=new AccessActor(user(Role.ADMIN),ids.newId(),Role.ADMIN);own=context();foreign=context();act(admin);}
    @AfterEach void clear(){SecurityContextHolder.clearContext();}
    record Fixture(UUID line,UUID pilot,UUID vehicle,UUID ownerUser,UUID pilotUser,UUID pilotAssignment,UUID vehicleAssignment,UUID scheme){ }
    UUID user(Role role){UUID id=ids.newId();String username="ledger."+id;jdbc.update("INSERT INTO tuctuc.usuario(id,username,email,password_hash,rol) VALUES (?,?,?,?,?)",id,username,username+"@example.test","isolated-test-no-login",role.name());return id;}
    Fixture context(){
        UUID ownerUser=user(Role.PROPIETARIO),pilotUser=user(Role.PILOTO),owner=ids.newId(),pilot=ids.newId(),line=ids.newId(),vehicle=ids.newId(),pa=ids.newId(),va=ids.newId(),schema=ids.newId();
        jdbc.update("INSERT INTO tuctuc.propietario(id,usuario_id,nombre) VALUES (?,?,?)",owner,ownerUser,"Propietario ledger");
        jdbc.update("INSERT INTO tuctuc.piloto(id,usuario_id,nombre,licencia,fecha_ingreso) VALUES (?,?,?,?,?)",pilot,pilotUser,"Piloto ledger","LIC",today.minusDays(100));
        jdbc.update("INSERT INTO tuctuc.linea(id,numero,propietario_id) VALUES (?,?,?)",line,("L-"+line.toString().replace("-","").substring(8)).toUpperCase(Locale.ROOT),owner);
        jdbc.update("INSERT INTO tuctuc.tuc_tuc(id,placa,marca,modelo,anio,color,propietario_id) VALUES (?,?,?,?,?,?,?)",vehicle,("Q"+vehicle.toString().replace("-","").substring(20)).toUpperCase(Locale.ROOT),"Bajaj","RE",2026,"Rojo",owner);
        Timestamp since=Timestamp.from(today.minusDays(100).atStartOfDay(ZoneId.of("America/Guatemala")).toInstant());
        jdbc.update("INSERT INTO tuctuc.asignacion_piloto(id,piloto_id,linea_id,desde,motivo,registrado_por) VALUES (?,?,?,?,?,?)",pa,pilot,line,since,"Fixture histórico aislado",admin.userId());
        jdbc.update("INSERT INTO tuctuc.linea_tuc_tuc(id,linea_id,tuc_tuc_id,desde,motivo,registrado_por) VALUES (?,?,?,?,?,?)",va,line,vehicle,since,"Fixture histórico aislado",admin.userId());
        jdbc.update("INSERT INTO tuctuc.cuota_esquema(id,linea_id,vigente_desde,registrado_por) VALUES (?,?,?,?)",schema,line,today.minusDays(100),admin.userId());
        for(int day=1;day<=7;day++)jdbc.update("INSERT INTO tuctuc.cuota_esquema_dia(esquema_id,dia_semana,monto) VALUES (?,?,110)",schema,day);
        return new Fixture(line,pilot,vehicle,ownerUser,pilotUser,pa,va,schema);
    }
    UUID quota(Fixture fixture,LocalDate date){UUID id=ids.newId();var cut=Timestamp.from(date.atTime(0,5).atZone(ZoneId.of("America/Guatemala")).toInstant());jdbc.update("INSERT INTO tuctuc.cuota_diaria(id,linea_id,piloto_id,tuc_tuc_id,asignacion_piloto_id,linea_tuc_tuc_id,esquema_id,fecha,corte_at,monto_esperado,monto_exigible) VALUES (?,?,?,?,?,?,?,?,?,110,110)",id,fixture.line(),fixture.pilot(),fixture.vehicle(),fixture.pilotAssignment(),fixture.vehicleAssignment(),fixture.scheme(),date,cut);return id;}
    UUID reason(boolean exempt){UUID id=ids.newId();jdbc.update("INSERT INTO tuctuc.motivo_no_entrega(id,nombre,exonera,cuenta_dia_trabajado) VALUES (?,?,?,?)",id,"Motivo ledger "+id,exempt,false);return id;}
    QuotaOperationDtos.Payment payment(Fixture fixture,String amount,LocalDate date){return new QuotaOperationDtos.Payment(fixture.line(),fixture.pilot(),date,amount,"EFECTIVO","ANTIGUEDAD",List.of(),null);}
    int receipt(UUID op){return jdbc.queryForObject("SELECT count(*) FROM tuctuc.idempotency_record WHERE operation_id=?",Integer.class,op);}
    static UsernamePasswordAuthenticationToken auth(AccessActor actor){return new UsernamePasswordAuthenticationToken(actor,"test-only",List.of(new SimpleGrantedAuthority("ROLE_"+actor.role().name())));}
    static void act(AccessActor actor){SecurityContextHolder.getContext().setAuthentication(auth(actor));}
}
