package com.tuctuc.database;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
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

/** Process metadata constraints, independent of generation service behavior. */
@Testcontainers
class QuotaProcessSchemaIT {
    @Container static final PostgreSQLContainer POSTGRES=new PostgreSQLContainer("postgres:16-alpine");
    private static final UUID ACTOR=UUID.randomUUID();
    private static OffsetDateTime beforeMigration,afterMigration,coverage;
    private static Flyway flyway;

    @BeforeAll static void migrateExistingLedger()throws SQLException {
        migrator("5").migrate();
        try(var connection=connect()) {
            execute(connection,"INSERT INTO tuctuc.usuario(id,username,email,password_hash,rol) VALUES(?,'process.admin','process.admin@fixture.test','schema-fixture-only','ADMIN')",ACTOR);
            beforeMigration=serverTime(connection);
        }
        flyway=migrator("6");assertEquals(1,flyway.migrate().migrationsExecuted);
        try(var connection=connect()) {
            afterMigration=serverTime(connection);
            try(var statement=connection.createStatement();var result=statement.executeQuery("SELECT cobertura_desde FROM tuctuc.cuota_generacion_cursor")) {
                assertTrue(result.next());coverage=result.getObject(1,OffsetDateTime.class);
            }
        }
        assertEquals(0,count("SELECT count(*) FROM tuctuc.cuota_diaria"));
        assertEquals(0,count("SELECT count(*) FROM tuctuc.pago_cuota"));
    }

    @Test void migrationCreatesOnlyOneHonestTechnicalCursorAndPreservesHistory()throws SQLException {
        flyway.validate();assertEquals(0,flyway.migrate().migrationsExecuted);
        assertEquals(1,count("SELECT count(*) FROM tuctuc.cuota_generacion_cursor WHERE proceso='CUOTAS_DIARIAS' AND ultima_fecha IS NULL AND version=0"));
        assertFalse(coverage.isBefore(beforeMigration));assertFalse(coverage.isAfter(afterMigration));
        assertEquals(1,count("SELECT count(*) FROM tuctuc.usuario_estado_historial WHERE usuario_id=? AND hasta IS NULL",ACTOR));
        assertEquals(6,count("SELECT count(*) FROM tuctuc.flyway_schema_history WHERE success AND version IS NOT NULL"));
    }

    @Test void cursorCanAdvanceForACompleteDayWithoutAnyQuota()throws SQLException {
        LocalDate day=firstEligibleDate();
        rollback(connection -> {
            execution(connection,UUID.randomUUID(),day,"EXITO",0,0,0,null);
            execute(connection,"UPDATE tuctuc.cuota_generacion_cursor SET ultima_fecha=?,updated_at=clock_timestamp(),version=version+1 WHERE proceso='CUOTAS_DIARIAS'",day);
            assertEquals(0,count(connection,"SELECT count(*) FROM tuctuc.cuota_diaria"));
            assertEquals(1,count(connection,"SELECT count(*) FROM tuctuc.cuota_generacion_cursor WHERE ultima_fecha=? AND version=1",day));
        });
    }

    @Test void cursorRejectsChangedCoverageBackwardProgressAndDatesBeforeCoverage()throws SQLException {
        state("55000",() -> rollback(connection -> execute(connection,"UPDATE tuctuc.cuota_generacion_cursor SET cobertura_desde=cobertura_desde-interval '1 day'")));
        state("23514",() -> rollback(connection -> execute(connection,"UPDATE tuctuc.cuota_generacion_cursor SET ultima_fecha=?",firstEligibleDate().minusDays(1))));
        state("55000",() -> rollback(connection -> {
            execute(connection,"UPDATE tuctuc.cuota_generacion_cursor SET ultima_fecha=?",firstEligibleDate().plusDays(1));
            execute(connection,"UPDATE tuctuc.cuota_generacion_cursor SET ultima_fecha=?",firstEligibleDate());
        }));
        state("55000",() -> rollback(connection -> execute(connection,"DELETE FROM tuctuc.cuota_generacion_cursor")));
    }

    @Test void failuresCanBeRetriedButSuccessfulDatesAreUnique()throws SQLException {
        LocalDate day=LocalDate.parse("2030-01-01");
        rollback(connection -> {
            execution(connection,UUID.randomUUID(),day,"FALLO",0,0,0,"GenerationFailed");
            execution(connection,UUID.randomUUID(),day,"FALLO",0,0,0,"RETRY_FAILED");
            execution(connection,UUID.randomUUID(),day,"EXITO",0,3,1,null);
            assertEquals(3,count(connection,"SELECT count(*) FROM tuctuc.cuota_generacion_ejecucion WHERE fecha=?",day));
            assertEquals(1,count(connection,"SELECT count(*) FROM tuctuc.cuota_generacion_cursor WHERE ultima_fecha IS NULL"));
            assertEquals("23505",assertThrows(SQLException.class,() -> execution(connection,UUID.randomUUID(),day,"EXITO",0,0,0,null)).getSQLState());
        });
    }

    @Test void executionRejectsNegativeCountersUnsafeErrorsAndNonfiniteTimes()throws SQLException {
        LocalDate day=LocalDate.parse("2030-02-01");
        state("23514",() -> rollback(connection -> execution(connection,UUID.randomUUID(),day,"EXITO",-1,0,0,null)));
        state("23514",() -> rollback(connection -> execution(connection,UUID.randomUUID(),day,"FALLO",0,0,0,"SQL: private data")));
        state("23514",() -> rollback(connection -> execution(connection,UUID.randomUUID(),day,"FALLO",1,0,0,"FAILED")));
        state("23514",() -> rollback(connection -> execution(connection,UUID.randomUUID(),day,"EXITO",0,0,0,"FAILED")));
        state("23514",() -> rollback(connection -> execute(connection,"INSERT INTO tuctuc.cuota_generacion_ejecucion(id,fecha,estado,inicio,fin) VALUES(?,'2030-02-01','EXITO','-infinity','infinity')",UUID.randomUUID())));
    }

    @Test void finalManualBatchKeepsExactContiguousProgressAndEmptyBatchIsExplicit()throws SQLException {
        rollback(connection -> {
            UUID empty=UUID.randomUUID(),batch=UUID.randomUUID();
            execute(connection,"INSERT INTO tuctuc.cuota_generacion_lote(id,hasta,registrado_por) VALUES(?,'2030-03-01',?)",empty,ACTOR);
            execute(connection,"""
                    INSERT INTO tuctuc.cuota_generacion_lote(id,hasta,desde,ultima_fecha,fechas_procesadas,generadas,omitidas,no_evaluables,registrado_por)
                    VALUES(?,'2030-03-03','2030-03-01','2030-03-03',3,1,2,0,?)
                    """,batch,ACTOR);
            assertEquals(1,count(connection,"SELECT count(*) FROM tuctuc.cuota_generacion_lote WHERE id=? AND desde IS NULL AND ultima_fecha IS NULL AND fechas_procesadas=0 AND generadas=0",empty));
            assertEquals(1,count(connection,"SELECT count(*) FROM tuctuc.cuota_generacion_lote WHERE id=? AND fechas_procesadas=3 AND generadas=1 AND omitidas=2",batch));
        });
        state("23514",() -> rollback(connection -> execute(connection,"INSERT INTO tuctuc.cuota_generacion_lote(id,hasta,desde) VALUES(?,'2030-03-01','2030-03-02')",UUID.randomUUID())));
        state("23514",() -> rollback(connection -> execute(connection,"INSERT INTO tuctuc.cuota_generacion_lote(id,hasta,generadas) VALUES(?,'2030-03-01',1)",UUID.randomUUID())));
        state("23514",() -> rollback(connection -> execute(connection,"INSERT INTO tuctuc.cuota_generacion_lote(id,hasta,desde,ultima_fecha,fechas_procesadas) VALUES(?,'2031-03-03','2030-03-01','2031-03-03',368)",UUID.randomUUID())));
    }

    @Test void executionAndManualBatchAreImmutableAndRollbackLeavesNoSuccessRecord()throws SQLException {
        UUID execution=UUID.randomUUID(),batch=UUID.randomUUID();
        rollback(connection -> {
            execution(connection,execution,LocalDate.parse("2030-04-01"),"EXITO",0,0,0,null);
            execute(connection,"INSERT INTO tuctuc.cuota_generacion_lote(id,hasta) VALUES(?,'2030-04-01')",batch);
        });
        assertEquals(0,count("SELECT count(*) FROM tuctuc.cuota_generacion_ejecucion WHERE id=?",execution));
        assertEquals(0,count("SELECT count(*) FROM tuctuc.cuota_generacion_lote WHERE id=?",batch));
        state("55000",() -> rollback(connection -> {
            execution(connection,execution,LocalDate.parse("2030-04-01"),"EXITO",0,0,0,null);
            execute(connection,"UPDATE tuctuc.cuota_generacion_ejecucion SET generadas=1 WHERE id=?",execution);
        }));
        state("55000",() -> rollback(connection -> {
            execute(connection,"INSERT INTO tuctuc.cuota_generacion_lote(id,hasta) VALUES(?,'2030-04-01')",batch);
            execute(connection,"DELETE FROM tuctuc.cuota_generacion_lote WHERE id=?",batch);
        }));
    }

    @Test void concurrentWritersCannotCreateTwoSuccessfulExecutionsForOneDay()throws Exception {
        var ready=new CountDownLatch(2);var start=new CountDownLatch(1);var results=new ArrayList<String>();
        try(var workers=Executors.newFixedThreadPool(2)) {
            var tasks=new ArrayList<java.util.concurrent.Future<String>>();
            for(int index=0;index<2;index++) tasks.add(workers.submit(() -> {
                ready.countDown();assertTrue(start.await(10,TimeUnit.SECONDS));
                try(var connection=connect()) {
                    execution(connection,UUID.randomUUID(),LocalDate.parse("2030-12-01"),"EXITO",0,0,0,null);
                    return "OK";
                }catch(SQLException conflict) {return conflict.getSQLState();}
            }));
            assertTrue(ready.await(10,TimeUnit.SECONDS));start.countDown();
            for(var task:tasks) results.add(task.get(15,TimeUnit.SECONDS));
        }
        assertEquals(1,results.stream().filter("OK"::equals).count());
        assertEquals(1,results.stream().filter("23505"::equals).count());
    }

    private static void execution(Connection connection,UUID id,LocalDate day,String state,int generated,int skipped,int unknown,String error)throws SQLException {
        execute(connection,"""
                INSERT INTO tuctuc.cuota_generacion_ejecucion(id,fecha,estado,generadas,omitidas,no_evaluables,error_codigo,inicio,fin)
                VALUES(?,?,?,?,?,?,?,clock_timestamp(),clock_timestamp())
                """,id,day,state,generated,skipped,unknown,error);
    }

    private static LocalDate firstEligibleDate() {
        var local=coverage.atZoneSameInstant(ZoneId.of("America/Guatemala"));var date=local.toLocalDate();
        return date.atTime(0,5).atZone(local.getZone()).toInstant().isBefore(coverage.toInstant())?date.plusDays(1):date;
    }

    private static void rollback(SqlAction action)throws SQLException {
        try(var connection=connect()) {connection.setAutoCommit(false);try {action.run(connection);}finally {connection.rollback();}}
    }

    private static Flyway migrator(String target) {
        return Flyway.configure().dataSource(POSTGRES.getJdbcUrl(),POSTGRES.getUsername(),POSTGRES.getPassword())
                .defaultSchema("tuctuc").locations("classpath:db/migration").target(target).cleanDisabled(true).load();
    }

    private static Connection connect()throws SQLException {return DriverManager.getConnection(POSTGRES.getJdbcUrl(),POSTGRES.getUsername(),POSTGRES.getPassword());}
    private static void execute(Connection connection,String sql,Object... values)throws SQLException {
        try(var statement=connection.prepareStatement(sql)) {for(int index=0;index<values.length;index++) statement.setObject(index+1,values[index]);statement.executeUpdate();}
    }
    private static int count(String sql,Object... values)throws SQLException {try(var connection=connect()){return count(connection,sql,values);}}
    private static int count(Connection connection,String sql,Object... values)throws SQLException {
        try(var statement=connection.prepareStatement(sql)) {for(int index=0;index<values.length;index++) statement.setObject(index+1,values[index]);try(var result=statement.executeQuery()){assertTrue(result.next());return result.getInt(1);}}
    }
    private static OffsetDateTime serverTime(Connection connection)throws SQLException {
        try(var statement=connection.createStatement();var result=statement.executeQuery("SELECT clock_timestamp()")){assertTrue(result.next());return result.getObject(1,OffsetDateTime.class);}
    }
    private static void state(String expected,ThrowingAction action){assertEquals(expected,assertThrows(SQLException.class,action::run).getSQLState());}
    @FunctionalInterface private interface SqlAction {void run(Connection connection)throws SQLException;}
    @FunctionalInterface private interface ThrowingAction {void run()throws SQLException;}
}
