package com.tuctuc.database;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import static org.junit.jupiter.api.Assertions.*;

/** Real ledger constraints on an isolated PostgreSQL16, without application mocks. */
@Testcontainers
class QuotaLedgerSchemaIT {
    @Container static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");
    private static final UUID ADMIN = UUID.randomUUID();
    private static final UUID REASON = UUID.randomUUID();
    private static final LocalDate FIRST = LocalDate.parse("2027-01-01");
    private static Flyway flyway;

    @BeforeAll static void upgradeCatalogs() throws SQLException {
        migrator("4").migrate();
        try (var connection = connect()) {
            user(connection, ADMIN, "ADMIN");
            execute(connection, "INSERT INTO tuctuc.motivo_no_entrega(id,nombre,exonera,cuenta_dia_trabajado) VALUES(?,'Ledger fixture exemption',true,false)", REASON);
        }
        flyway = migrator("5"); assertEquals(1, flyway.migrate().migrationsExecuted);
        for (String table : List.of("cuota_diaria", "pago_cuota", "pago_cuota_aplicacion", "cuota_ajuste", "cuota_exoneracion_lote")) {
            assertEquals(0, count("SELECT count(*) FROM tuctuc." + table));
        }
    }

    @Test void migrationPreservesCatalogsAndActivityAndRemainsRepeatable() throws SQLException {
        flyway.validate(); assertEquals(0, flyway.migrate().migrationsExecuted);
        assertEquals(1, count("SELECT count(*) FROM tuctuc.motivo_no_entrega WHERE id=? AND exonera", REASON));
        assertEquals(1, count("SELECT count(*) FROM tuctuc.usuario_estado_historial WHERE usuario_id=? AND activo AND hasta IS NULL", ADMIN));
        assertEquals(5, count("SELECT count(*) FROM tuctuc.flyway_schema_history WHERE success AND version IS NOT NULL"));
    }

    @Test void quotasRequireUniqueDateAndMatchingHistoricalContext() throws SQLException {
        Fixture f = fixture(); UUID q = quota(f, FIRST);
        state("23505", () -> quota(f, FIRST));
        state("23514", () -> transaction(connection -> insertQuota(connection,
                new Fixture(f.line(), UUID.randomUUID(), f.vehicle(), f.pilotAssignment(), f.vehicleAssignment(), f.scheme()), UUID.randomUUID(), FIRST.plusDays(1))));
        state("55000", () -> transaction(connection -> execute(connection, "UPDATE tuctuc.cuota_diaria SET monto_esperado=120 WHERE id=?", q)));
        state("55000", () -> transaction(connection -> execute(connection, "DELETE FROM tuctuc.cuota_diaria WHERE id=?", q)));
        state("23503", () -> transaction(connection -> execute(connection, "DELETE FROM tuctuc.asignacion_piloto WHERE id=?", f.pilotAssignment())));
    }

    @Test void moneyAndStatesRejectNanNegativeAndOverpaidValues() throws SQLException {
        Fixture f = fixture(); UUID q = quota(f, FIRST);
        state("23514", () -> transaction(connection -> execute(connection, "UPDATE tuctuc.cuota_diaria SET monto_pagado=111,estado='PARCIAL' WHERE id=?", q)));
        state("23514", () -> transaction(connection -> execute(connection, "UPDATE tuctuc.cuota_diaria SET monto_exigible='NaN' WHERE id=?", q)));
        state("23514", () -> transaction(connection -> execute(connection, "UPDATE tuctuc.cuota_diaria SET estado='ENTREGADA',fecha_cubierta='2027-01-01' WHERE id=?", q)));
        state("23514", () -> transaction(connection -> execute(connection, """
                INSERT INTO tuctuc.pago_cuota(id,linea_id,piloto_id,fecha_pago,monto_recibido,monto_sin_aplicar,metodo,recibido_por)
                VALUES(?,?,?,'2027-01-01','NaN',0,'EFECTIVO',?)
                """, UUID.randomUUID(), f.line(), f.pilot(), ADMIN)));
        state("23514", () -> transaction(connection -> payment(connection, f, UUID.randomUUID(), "-1", "0", FIRST)));
    }

    @Test void mandatorySplitApplies11011030AndLeavesExactly80() throws SQLException {
        Fixture f = fixture(); UUID first = quota(f, FIRST), second = quota(f, FIRST.plusDays(1)), third = quota(f, FIRST.plusDays(2));
        UUID payment = UUID.randomUUID(), operation = UUID.randomUUID();
        transaction(connection -> {
            payment(connection, f, payment, "250", "0", FIRST.plusDays(2));
            apply(connection, payment, first, "110", "PAGO", FIRST.plusDays(2), operation);
            apply(connection, payment, second, "110", "PAGO", FIRST.plusDays(2), operation);
            apply(connection, payment, third, "30", "PAGO", FIRST.plusDays(2), operation);
            paid(connection, first, "110", FIRST.plusDays(2)); paid(connection, second, "110", FIRST.plusDays(2)); paid(connection, third, "30", null);
        });
        assertEquals("80.00", decimal("SELECT sum(monto_exigible-monto_pagado) FROM tuctuc.cuota_diaria WHERE linea_id=?", f.line()));
        assertEquals(2, count("SELECT count(*) FROM tuctuc.cuota_diaria WHERE linea_id=? AND estado='ENTREGADA'", f.line()));
        assertEquals(1, count("SELECT count(*) FROM tuctuc.cuota_diaria WHERE id=? AND estado='PARCIAL' AND monto_pagado=30", third));
        assertEquals(3, count("SELECT count(*) FROM tuctuc.pago_cuota_aplicacion WHERE pago_id=?", payment));
    }

    @Test void explicitAdvanceUsesSamePaymentAndConservesRemainingMoney() throws SQLException {
        Fixture f = fixture(); UUID q = quota(f, FIRST); UUID payment = UUID.randomUUID();
        transaction(connection -> payment(connection, f, payment, "50", "50", FIRST));
        transaction(connection -> {
            execute(connection, "UPDATE tuctuc.pago_cuota SET monto_sin_aplicar=30,version=version+1 WHERE id=?", payment);
            apply(connection, payment, q, "20", "ANTICIPO", FIRST.plusDays(1), UUID.randomUUID());
            paid(connection, q, "20", null);
        });
        assertEquals("30.00", decimal("SELECT monto_sin_aplicar FROM tuctuc.pago_cuota WHERE id=?", payment));
        assertEquals(1, count("SELECT count(*) FROM tuctuc.pago_cuota WHERE linea_id=? AND monto_recibido=50", f.line()));
        assertEquals(1, count("SELECT count(*) FROM tuctuc.pago_cuota_aplicacion WHERE pago_id=? AND origen='ANTICIPO'", payment));
    }

    @Test void completeReversalRetainsOriginalApplicationsAndRestoresQuotaDebt() throws SQLException {
        Fixture f = fixture(); UUID q = quota(f, FIRST); UUID payment = UUID.randomUUID();
        transaction(connection -> {
            payment(connection, f, payment, "150", "40", FIRST);
            apply(connection, payment, q, "110", "PAGO", FIRST, UUID.randomUUID()); paid(connection, q, "110", FIRST);
        });
        transaction(connection -> {
            execute(connection, """
                    UPDATE tuctuc.pago_cuota SET estado='REVERTIDO',monto_sin_aplicar=0,
                    revertido_por=?,motivo_reversion='Explicit fixture correction',revertido_en=clock_timestamp(),version=version+1 WHERE id=?
                    """, ADMIN, payment);
            paid(connection, q, "0", null);
        });
        assertEquals(1, count("SELECT count(*) FROM tuctuc.pago_cuota_aplicacion WHERE pago_id=? AND monto=110", payment));
        assertEquals(1, count("SELECT count(*) FROM tuctuc.pago_cuota WHERE id=? AND monto_recibido=150 AND monto_sin_aplicar=0 AND estado='REVERTIDO'", payment));
        assertEquals(1, count("SELECT count(*) FROM tuctuc.cuota_diaria WHERE id=? AND estado='PENDIENTE' AND monto_pagado=0 AND fecha_cubierta IS NULL", q));
        state("55000", () -> transaction(connection -> execute(connection, "UPDATE tuctuc.pago_cuota SET estado='CONFIRMADO',revertido_por=NULL,motivo_reversion=NULL,revertido_en=NULL WHERE id=?", payment)));
    }

    @Test void partialAdjustmentPreservesOriginalAndLaterPaymentVersionsAreAllowed() throws SQLException {
        Fixture f = fixture(); UUID q = quota(f, FIRST);
        transaction(connection -> adjustment(connection, q, "110", "50", 0, null));
        assertEquals(1, count("SELECT count(*) FROM tuctuc.cuota_diaria WHERE id=? AND monto_esperado=110 AND monto_exigible=50 AND version=1", q));
        UUID payment = UUID.randomUUID();
        transaction(connection -> {
            payment(connection, f, payment, "50", "0", FIRST);
            apply(connection, payment, q, "50", "PAGO", FIRST, UUID.randomUUID()); paid(connection, q, "50", FIRST);
        });
        assertEquals(1, count("SELECT count(*) FROM tuctuc.cuota_diaria WHERE id=? AND estado='ENTREGADA' AND version=2 AND monto_exigible=50", q));
        assertEquals(1, count("SELECT count(*) FROM tuctuc.cuota_ajuste WHERE cuota_id=? AND version_nueva=1 AND monto_exigible_nuevo=50", q));
    }

    @Test void completeIndividualExemptionNeedsAnAdjustmentButNoBatchAndCannotReopen() throws SQLException {
        Fixture f = fixture(); UUID q = quota(f, FIRST);
        transaction(connection -> adjustment(connection, q, "110", "0", 0, null));
        assertEquals(1, count("SELECT count(*) FROM tuctuc.cuota_diaria WHERE id=? AND estado='EXONERADA' AND monto_exigible=0 AND monto_esperado=110 AND exoneracion_lote_id IS NULL", q));
        assertEquals(1, count("SELECT count(*) FROM tuctuc.cuota_ajuste WHERE cuota_id=? AND monto_exigible_nuevo=0", q));
        state("55000", () -> transaction(connection -> execute(connection, "UPDATE tuctuc.cuota_diaria SET monto_exigible=110,estado='PENDIENTE' WHERE id=?", q)));
    }

    @Test void incompleteOrUnbalancedTransactionsRollbackAllEffectsAtCommit() throws SQLException {
        Fixture f = fixture(); UUID q = quota(f, FIRST); UUID payment = UUID.randomUUID();
        state("23514", () -> transaction(connection -> payment(connection, f, payment, "110", "0", FIRST)));
        assertEquals(0, count("SELECT count(*) FROM tuctuc.pago_cuota WHERE id=?", payment));
        state("23514", () -> transaction(connection -> execute(connection, "UPDATE tuctuc.cuota_diaria SET monto_exigible=50,version=version+1 WHERE id=?", q)));
        assertEquals(1, count("SELECT count(*) FROM tuctuc.cuota_diaria WHERE id=? AND monto_exigible=110 AND version=0", q));
        state("23514", () -> transaction(connection -> {
            payment(connection, f, payment, "20", "0", FIRST);
            apply(connection, payment, q, "20", "PAGO", FIRST, UUID.randomUUID());
            // Deliberately omit the cuota total update: the deferred check rejects commit.
        }));
        assertEquals(0, count("SELECT count(*) FROM tuctuc.pago_cuota WHERE id=?", payment));
        assertEquals(0, count("SELECT count(*) FROM tuctuc.pago_cuota_aplicacion WHERE pago_id=?", payment));
    }

    @Test void applicationCannotCrossPilotOrLineAndCannotPredateTheQuota() throws SQLException {
        Fixture f = fixture(), foreign = fixture(); UUID own = quota(f, FIRST), other = quota(foreign, FIRST);
        UUID payment = UUID.randomUUID(); transaction(connection -> payment(connection, f, payment, "110", "110", FIRST.minusDays(1)));
        state("23514", () -> transaction(connection -> apply(connection, payment, other, "10", "ANTICIPO", FIRST, UUID.randomUUID())));
        state("23514", () -> transaction(connection -> apply(connection, payment, own, "10", "PAGO", FIRST.minusDays(1), UUID.randomUUID())));
        state("23514", () -> transaction(connection -> apply(connection, payment, own, "10", "ANTICIPO", FIRST.minusDays(1), UUID.randomUUID())));
    }

    @Test void applicationsAdjustmentsBatchesAndOriginalPaymentsCannotBeEdited() throws SQLException {
        Fixture f = fixture(); UUID q = quota(f, FIRST); UUID payment = UUID.randomUUID();
        transaction(connection -> {
            adjustment(connection, q, "110", "50", 0, null);
        });
        transaction(connection -> {
            payment(connection, f, payment, "20", "0", FIRST);
            apply(connection, payment, q, "20", "PAGO", FIRST, UUID.randomUUID()); paid(connection, q, "20", null);
        });
        state("55000", () -> transaction(connection -> execute(connection, "UPDATE tuctuc.pago_cuota_aplicacion SET monto=1 WHERE pago_id=?", payment)));
        state("55000", () -> transaction(connection -> execute(connection, "DELETE FROM tuctuc.pago_cuota_aplicacion WHERE pago_id=?", payment)));
        state("55000", () -> transaction(connection -> execute(connection, "UPDATE tuctuc.cuota_ajuste SET monto_exigible_nuevo=40 WHERE cuota_id=?", q)));
        state("55000", () -> transaction(connection -> execute(connection, "UPDATE tuctuc.pago_cuota SET monto_recibido=21 WHERE id=?", payment)));
        state("55000", () -> transaction(connection -> execute(connection, "DELETE FROM tuctuc.pago_cuota WHERE id=?", payment)));
    }

    @Test void adjustingWhileApplicationsAreEffectiveIsRejectedEvenWhenTotalsStillMatch() throws SQLException {
        Fixture f = fixture(); UUID q = quota(f, FIRST); UUID payment = UUID.randomUUID();
        transaction(connection -> {
            payment(connection, f, payment, "20", "0", FIRST);
            apply(connection, payment, q, "20", "PAGO", FIRST, UUID.randomUUID()); paid(connection, q, "20", null);
        });
        state("23514", () -> transaction(connection -> {
            adjustmentEvent(connection, q, "110", "50", 1);
            execute(connection, "UPDATE tuctuc.cuota_diaria SET monto_exigible=50,version=2 WHERE id=?", q);
        }));
        assertEquals(1, count("SELECT count(*) FROM tuctuc.cuota_diaria WHERE id=? AND monto_exigible=110 AND monto_pagado=20 AND version=1", q));
        assertEquals(0, count("SELECT count(*) FROM tuctuc.cuota_ajuste WHERE cuota_id=?", q));
    }

    @Test void batchExemptionRequiresMatchingLineRangeAndSnapshot() throws SQLException {
        Fixture f = fixture(); UUID q = quota(f, FIRST), batch = UUID.randomUUID();
        transaction(connection -> {
            execute(connection, """
                    INSERT INTO tuctuc.cuota_exoneracion_lote(id,linea_id,desde,hasta,motivo_id,motivo_nombre,motivo_exonera,motivo_cuenta_dia_trabajado,registrado_por)
                    VALUES(?,?,?,?,?,'Ledger fixture exemption',true,false,?)
                    """, batch, f.line(), FIRST, FIRST.plusDays(1), REASON, ADMIN);
            adjustment(connection, q, "110", "0", 0, batch);
        });
        assertEquals(1, count("SELECT count(*) FROM tuctuc.cuota_diaria WHERE id=? AND exoneracion_lote_id=? AND estado='EXONERADA'", q, batch));
        state("55000", () -> transaction(connection -> execute(connection, "UPDATE tuctuc.cuota_exoneracion_lote SET motivo_nombre='Changed' WHERE id=?", batch)));
        Fixture other = fixture(); UUID otherQuota = quota(other, FIRST);
        state("23514", () -> transaction(connection -> adjustment(connection, otherQuota, "110", "0", 0, batch)));
        assertEquals(1, count("SELECT count(*) FROM tuctuc.cuota_diaria WHERE id=? AND estado='PENDIENTE'", otherQuota));
    }

    @Test void concurrentApplicationsCannotSpendAnAdvanceTwice() throws Exception {
        Fixture f = fixture(); UUID q = quota(f, FIRST), payment = UUID.randomUUID();
        transaction(connection -> payment(connection, f, payment, "50", "50", FIRST));
        var ready = new CountDownLatch(2); var start = new CountDownLatch(1); var outcomes = new ArrayList<String>();
        try (var workers = Executors.newFixedThreadPool(2)) {
            var tasks = new ArrayList<java.util.concurrent.Future<String>>();
            for (int index=0;index<2;index++) tasks.add(workers.submit(() -> {
                ready.countDown(); assertTrue(start.await(10,TimeUnit.SECONDS));
                try {
                    transaction(connection -> {
                        execute(connection,"UPDATE tuctuc.pago_cuota SET monto_sin_aplicar=monto_sin_aplicar-40,version=version+1 WHERE id=?",payment);
                        apply(connection,payment,q,"40","ANTICIPO",FIRST,UUID.randomUUID());
                        execute(connection,"UPDATE tuctuc.cuota_diaria SET monto_pagado=monto_pagado+40,estado='PARCIAL',version=version+1 WHERE id=?",q);
                    }); return "OK";
                } catch(SQLException conflict) { return conflict.getSQLState(); }
            }));
            assertTrue(ready.await(10,TimeUnit.SECONDS));start.countDown();
            for(var task:tasks) outcomes.add(task.get(15,TimeUnit.SECONDS));
        }
        assertEquals(1,outcomes.stream().filter("OK"::equals).count());
        assertEquals(1,outcomes.stream().filter("23514"::equals).count());
        assertEquals("10.00",decimal("SELECT monto_sin_aplicar FROM tuctuc.pago_cuota WHERE id=?",payment));
        assertEquals(1,count("SELECT count(*) FROM tuctuc.pago_cuota_aplicacion WHERE pago_id=?",payment));
    }

    private static Fixture fixture() throws SQLException {
        UUID ownerUser=UUID.randomUUID(),owner=UUID.randomUUID(),pilotUser=UUID.randomUUID(),pilot=UUID.randomUUID();
        UUID line=UUID.randomUUID(),vehicle=UUID.randomUUID(),pa=UUID.randomUUID(),va=UUID.randomUUID(),scheme=UUID.randomUUID();
        transaction(connection -> {
            user(connection,ownerUser,"PROPIETARIO");user(connection,pilotUser,"PILOTO");
            execute(connection,"INSERT INTO tuctuc.propietario(id,usuario_id,nombre) VALUES(?,?,'Ledger owner')",owner,ownerUser);
            execute(connection,"INSERT INTO tuctuc.piloto(id,usuario_id,nombre,licencia,fecha_ingreso) VALUES(?,?,'Ledger pilot','FIXTURE','2026-01-01')",pilot,pilotUser);
            execute(connection,"INSERT INTO tuctuc.linea(id,numero,propietario_id) VALUES(?,?,?)",line,line.toString().replace("-", "").toUpperCase(java.util.Locale.ROOT),owner);
            execute(connection,"INSERT INTO tuctuc.tuc_tuc(id,placa,marca,modelo,anio,color,propietario_id) VALUES(?,?,'Fixture','Fixture',2026,'Rojo',?)",vehicle,vehicle.toString().substring(0,16).toUpperCase(java.util.Locale.ROOT),owner);
            execute(connection,"INSERT INTO tuctuc.asignacion_piloto(id,linea_id,piloto_id,desde,motivo,registrado_por) VALUES(?,?,?,'2026-01-01T00:00:00Z','Fixture',?)",pa,line,pilot,ADMIN);
            execute(connection,"INSERT INTO tuctuc.linea_tuc_tuc(id,linea_id,tuc_tuc_id,desde,motivo,registrado_por) VALUES(?,?,?,'2026-01-01T00:00:00Z','Fixture',?)",va,line,vehicle,ADMIN);
            execute(connection,"INSERT INTO tuctuc.cuota_esquema(id,linea_id,vigente_desde,registrado_por) VALUES(?,?,'2027-01-01',?)",scheme,line,ADMIN);
            for(int day=1;day<=7;day++) execute(connection,"INSERT INTO tuctuc.cuota_esquema_dia VALUES(?,?,110)",scheme,day);
        });
        return new Fixture(line,pilot,vehicle,pa,va,scheme);
    }

    private static void user(Connection connection,UUID id,String role)throws SQLException {
        String suffix=id.toString().replace("-", "");
        execute(connection,"INSERT INTO tuctuc.usuario(id,username,email,password_hash,rol) VALUES(?,?,?,'ledger-schema-test-only',?)",id,"ledger_"+suffix,suffix+"@fixture.test",role);
    }

    private static UUID quota(Fixture f,LocalDate date)throws SQLException {
        UUID id=UUID.randomUUID();transaction(connection -> insertQuota(connection,f,id,date));return id;
    }

    private static void insertQuota(Connection connection,Fixture f,UUID id,LocalDate date)throws SQLException {
        OffsetDateTime cutoff=date.atTime(0,5).atOffset(java.time.ZoneOffset.ofHours(-6));
        execute(connection,"""
                INSERT INTO tuctuc.cuota_diaria(id,linea_id,piloto_id,tuc_tuc_id,asignacion_piloto_id,linea_tuc_tuc_id,esquema_id,fecha,corte_at,monto_esperado,monto_exigible)
                VALUES(?,?,?,?,?,?,?,?,?,110,110)
                """,id,f.line(),f.pilot(),f.vehicle(),f.pilotAssignment(),f.vehicleAssignment(),f.scheme(),date,cutoff);
    }

    private static void payment(Connection connection,Fixture f,UUID id,String received,String remaining,LocalDate date)throws SQLException {
        execute(connection,"""
                INSERT INTO tuctuc.pago_cuota(id,linea_id,piloto_id,fecha_pago,monto_recibido,monto_sin_aplicar,metodo,recibido_por)
                VALUES(?,?,?,?,?,?,'EFECTIVO',?)
                """,id,f.line(),f.pilot(),date,new BigDecimal(received),new BigDecimal(remaining),ADMIN);
    }

    private static void apply(Connection connection,UUID payment,UUID quota,String amount,String origin,LocalDate date,UUID operation)throws SQLException {
        execute(connection,"""
                INSERT INTO tuctuc.pago_cuota_aplicacion(id,pago_id,cuota_id,monto,origen,aplicado_por,fecha_aplicacion,operation_id)
                VALUES(?,?,?,?,?,?,?,?)
                """,UUID.randomUUID(),payment,quota,new BigDecimal(amount),origin,ADMIN,date,operation);
    }

    private static void paid(Connection connection,UUID quota,String amount,LocalDate covered)throws SQLException {
        String state=new BigDecimal(amount).signum()==0?"PENDIENTE":covered==null?"PARCIAL":"ENTREGADA";
        execute(connection,"UPDATE tuctuc.cuota_diaria SET monto_pagado=?,estado=?,fecha_cubierta=?,version=version+1 WHERE id=?",new BigDecimal(amount),state,covered,quota);
    }

    private static void adjustmentEvent(Connection connection,UUID quota,String previous,String next,long version)throws SQLException {
        execute(connection,"""
                INSERT INTO tuctuc.cuota_ajuste(id,cuota_id,monto_exigible_anterior,monto_exigible_nuevo,motivo_id,motivo_nombre,motivo_exonera,motivo_cuenta_dia_trabajado,registrado_por,operation_id,version_anterior,version_nueva)
                VALUES(?,?,?,?,?,'Ledger fixture exemption',true,false,?,?,?,?)
                """,UUID.randomUUID(),quota,new BigDecimal(previous),new BigDecimal(next),REASON,ADMIN,UUID.randomUUID(),version,version+1);
    }

    private static void adjustment(Connection connection,UUID quota,String previous,String next,long version,UUID batch)throws SQLException {
        adjustmentEvent(connection,quota,previous,next,version);
        execute(connection,"""
                UPDATE tuctuc.cuota_diaria SET monto_exigible=?,estado=?,motivo_id=?,motivo_nombre='Ledger fixture exemption',
                motivo_exonera=true,motivo_cuenta_dia_trabajado=false,exoneracion_lote_id=?,version=version+1 WHERE id=?
                """,new BigDecimal(next),new BigDecimal(next).signum()==0?"EXONERADA":"PENDIENTE",REASON,batch,quota);
    }

    private static void transaction(SqlAction action)throws SQLException {
        try(var connection=connect()) {
            connection.setAutoCommit(false);
            try {action.run(connection);connection.commit();}
            catch(SQLException|RuntimeException failure) {connection.rollback();throw failure;}
        }
    }

    private static Flyway migrator(String target) {
        return Flyway.configure().dataSource(POSTGRES.getJdbcUrl(),POSTGRES.getUsername(),POSTGRES.getPassword())
                .defaultSchema("tuctuc").locations("classpath:db/migration").target(target).cleanDisabled(true).load();
    }

    private static Connection connect()throws SQLException {
        return DriverManager.getConnection(POSTGRES.getJdbcUrl(),POSTGRES.getUsername(),POSTGRES.getPassword());
    }

    private static void execute(Connection connection,String sql,Object... values)throws SQLException {
        try(var statement=connection.prepareStatement(sql)) {
            for(int index=0;index<values.length;index++) statement.setObject(index+1,values[index]);
            statement.executeUpdate();
        }
    }

    private static int count(String sql,Object... values)throws SQLException {
        try(var connection=connect();var statement=connection.prepareStatement(sql)) {
            for(int index=0;index<values.length;index++) statement.setObject(index+1,values[index]);
            try(var result=statement.executeQuery()) {assertTrue(result.next());return result.getInt(1);}
        }
    }

    private static String decimal(String sql,Object... values)throws SQLException {
        try(var connection=connect();var statement=connection.prepareStatement(sql)) {
            for(int index=0;index<values.length;index++) statement.setObject(index+1,values[index]);
            try(var result=statement.executeQuery()) {assertTrue(result.next());return result.getBigDecimal(1).setScale(2).toPlainString();}
        }
    }

    private static void state(String expected,ThrowingAction action) {
        assertEquals(expected,assertThrows(SQLException.class,action::run).getSQLState());
    }
    @FunctionalInterface private interface SqlAction {void run(Connection connection)throws SQLException;}
    @FunctionalInterface private interface ThrowingAction {void run()throws SQLException;}
    private record Fixture(UUID line,UUID pilot,UUID vehicle,UUID pilotAssignment,UUID vehicleAssignment,UUID scheme) { }
}
