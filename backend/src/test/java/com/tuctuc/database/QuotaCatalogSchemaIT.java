package com.tuctuc.database;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.LocalDate;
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

/** Independent catalog constraints and actual V3 -> V4 upgrade on PostgreSQL16. */
@Testcontainers
class QuotaCatalogSchemaIT {
    @Container static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");
    private static final UUID ACTOR = UUID.randomUUID();
    private static final UUID OWNER = UUID.randomUUID();
    private static Flyway flyway;

    @BeforeAll static void migrateFromHistory() throws SQLException {
        migrator("3").migrate();
        try (var connection = connect()) {
            execute(connection, """
                    INSERT INTO tuctuc.usuario(id,username,email,password_hash,rol)
                    VALUES(?,'catalog.admin','catalog.admin@fixture.test','schema-test-only','ADMIN')
                    """, ACTOR);
            execute(connection, "INSERT INTO tuctuc.propietario(id,usuario_id,nombre) VALUES(?,?,'Fixture catalog owner')", OWNER, ACTOR);
        }
        flyway = migrator("4");
        assertEquals(1, flyway.migrate().migrationsExecuted);
    }

    @Test void upgradePreservesExistingActivityAndDoesNotCreateSeedCatalogs() throws SQLException {
        flyway.validate(); assertEquals(0, flyway.migrate().migrationsExecuted);
        assertEquals(1, count("SELECT count(*) FROM tuctuc.usuario_estado_historial WHERE usuario_id=? AND activo AND origen='CREACION' AND hasta IS NULL", ACTOR));
        assertEquals(1, count("SELECT count(*) FROM tuctuc.propietario WHERE id=?", OWNER));
        assertEquals(4, count("SELECT count(*) FROM tuctuc.flyway_schema_history WHERE success AND version IS NOT NULL"));
        // Other test methods may already have inserted their own catalog records.
        assertEquals(0, count("SELECT count(*) FROM tuctuc.motivo_no_entrega WHERE nombre NOT LIKE 'fixture_%'"));
        assertEquals(0, count("SELECT count(*) FROM information_schema.tables WHERE table_schema='tuctuc' AND table_name IN ('cuota_diaria','pago_cuota','pago_cuota_aplicacion')"));
    }

    @Test void weeklyAmountsAcceptZeroAndRejectNegativeOverflowInvalidOrDuplicateDays() throws SQLException {
        UUID scheme = scheme(line(), "2027-01-01", "2027-01-31");
        try (var connection = connect()) {
            for (int day = 1; day <= 7; day++) execute(connection,
                    "INSERT INTO tuctuc.cuota_esquema_dia(esquema_id,dia_semana,monto) VALUES(?,?,?)",
                    scheme, day, day == 7 ? new BigDecimal("0.00") : new BigDecimal("110.00"));
            assertEquals(7, count(connection, "SELECT count(*) FROM tuctuc.cuota_esquema_dia WHERE esquema_id=?", scheme));
            assertEquals(1, count(connection, "SELECT count(*) FROM tuctuc.cuota_esquema_dia WHERE esquema_id=? AND dia_semana=7 AND monto=0", scheme));
        }
        UUID empty = scheme(line(), "2027-01-01", null);
        state("23514", "INSERT INTO tuctuc.cuota_esquema_dia VALUES(?,1,-0.01)", empty);
        state("23514", "INSERT INTO tuctuc.cuota_esquema_dia VALUES(?,1,'NaN')", empty);
        state("22003", "INSERT INTO tuctuc.cuota_esquema_dia VALUES(?,1,10000000000.00)", empty);
        state("23514", "INSERT INTO tuctuc.cuota_esquema_dia VALUES(?,0,10.00)", empty);
        state("23514", "INSERT INTO tuctuc.cuota_esquema_dia VALUES(?,8,10.00)", empty);
        state("23505", "INSERT INTO tuctuc.cuota_esquema_dia VALUES(?,1,110.00)", scheme);
        try (var connection = connect()) {
            execute(connection, "INSERT INTO tuctuc.cuota_esquema_dia VALUES(?,1,9999999999.99)", empty);
        }
    }

    @Test void validityIsInclusiveAllowsAdjacentPeriodsAndExcludesOpenEndedOverlaps() throws SQLException {
        UUID line = line();
        scheme(line, "2028-02-01", "2028-02-28");
        scheme(line, "2028-02-29", "2028-02-29");
        scheme(line, "2028-03-01", null);
        state("23P01", insertSchemeSql(), UUID.randomUUID(), line, LocalDate.parse("2028-02-28"), LocalDate.parse("2028-02-28"), ACTOR);
        state("23P01", insertSchemeSql(), UUID.randomUUID(), line, LocalDate.parse("2029-01-01"), LocalDate.parse("2029-01-31"), ACTOR);
        assertEquals(3, count("SELECT count(*) FROM tuctuc.cuota_esquema WHERE linea_id=?", line));
        // A different line can use the same dates independently.
        scheme(line(), "2028-02-01", null);
    }

    @Test void datesAndVersionsRejectInvalidValues() throws SQLException {
        UUID line = line();
        state("23514", insertSchemeSql(), UUID.randomUUID(), line, LocalDate.parse("2027-02-02"), LocalDate.parse("2027-02-01"), ACTOR);
        state("23514", "INSERT INTO tuctuc.cuota_esquema(id,linea_id,vigente_desde,registrado_por) VALUES(?,?,'-infinity',?)", UUID.randomUUID(), line, ACTOR);
        UUID scheme = scheme(line, "2027-03-01", "2027-03-31");
        state("23514", "UPDATE tuctuc.cuota_esquema SET version=-1 WHERE id=?", scheme);
        state("23514", "UPDATE tuctuc.cuota_esquema SET updated_at=created_at-interval '1 second' WHERE id=?", scheme);
        UUID reason = reason("fixture_" + UUID.randomUUID());
        state("23514", "UPDATE tuctuc.motivo_no_entrega SET version=-1 WHERE id=?", reason);
        state("23514", "UPDATE tuctuc.motivo_no_entrega SET updated_at=created_at-interval '1 second' WHERE id=?", reason);
    }

    @Test void reasonsRequireTrimmedNonblankCaseInsensitiveUniqueNamesAndExplicitFlags() throws SQLException {
        String name = "fixture_" + UUID.randomUUID();
        UUID reason = reason(name);
        state("23505", "INSERT INTO tuctuc.motivo_no_entrega(id,nombre,exonera,cuenta_dia_trabajado) VALUES(?,?,true,false)", UUID.randomUUID(), name.toUpperCase(java.util.Locale.ROOT));
        state("23514", "INSERT INTO tuctuc.motivo_no_entrega(id,nombre,exonera,cuenta_dia_trabajado) VALUES(?,' ',true,false)", UUID.randomUUID());
        state("23514", "INSERT INTO tuctuc.motivo_no_entrega(id,nombre,exonera,cuenta_dia_trabajado) VALUES(?,' fixture_bad',true,false)", UUID.randomUUID());
        state("23502", "INSERT INTO tuctuc.motivo_no_entrega(id,nombre,exonera,cuenta_dia_trabajado) VALUES(?,'fixture_null_flag',NULL,false)", UUID.randomUUID());
        assertEquals(1, count("SELECT count(*) FROM tuctuc.motivo_no_entrega WHERE id=? AND activo AND exonera AND NOT cuenta_dia_trabajado AND version=0", reason));
    }

    @Test void foreignKeysPreserveReferencedLinesSchemasAndIdentities() throws SQLException {
        UUID line = line(); UUID scheme = scheme(line, "2027-01-01", null);
        try (var connection = connect()) { execute(connection, "INSERT INTO tuctuc.cuota_esquema_dia VALUES(?,1,0)", scheme); }
        state("23503", "DELETE FROM tuctuc.linea WHERE id=?", line);
        state("23503", "DELETE FROM tuctuc.cuota_esquema WHERE id=?", scheme);
        state("23503", "DELETE FROM tuctuc.usuario WHERE id=?", ACTOR);
        state("23503", insertSchemeSql(), UUID.randomUUID(), UUID.randomUUID(), LocalDate.parse("2027-01-01"), null, ACTOR);
        state("23503", "INSERT INTO tuctuc.cuota_esquema_dia VALUES(?,1,10)", UUID.randomUUID());
    }

    @Test void failedReplacementRollsBackClosingThePreviousPeriod() throws SQLException {
        UUID line = line(); UUID original = scheme(line, "2027-01-01", "2027-03-31");
        scheme(line, "2027-04-01", "2027-04-30");
        try (var connection = connect()) {
            connection.setAutoCommit(false);
            try {
                execute(connection, "UPDATE tuctuc.cuota_esquema SET vigente_hasta='2027-01-31',version=version+1 WHERE id=?", original);
                assertEquals("23P01", assertThrows(SQLException.class, () -> execute(connection, insertSchemeSql(),
                        UUID.randomUUID(), line, LocalDate.parse("2027-02-01"), null, ACTOR)).getSQLState());
            } finally { connection.rollback(); }
        }
        assertEquals(1, count("SELECT count(*) FROM tuctuc.cuota_esquema WHERE id=? AND vigente_hasta='2027-03-31' AND version=0", original));
        assertEquals(2, count("SELECT count(*) FROM tuctuc.cuota_esquema WHERE linea_id=?", line));
    }

    @Test void concurrentCatalogCreationCannotLeaveOverlappingSchemes() throws Exception {
        UUID line = line(); var ready = new CountDownLatch(2); var start = new CountDownLatch(1);
        var outcomes = new ArrayList<String>();
        try (var workers = Executors.newFixedThreadPool(2)) {
            var tasks = new ArrayList<java.util.concurrent.Future<String>>();
            for (int index = 0; index < 2; index++) tasks.add(workers.submit(() -> {
                ready.countDown(); assertTrue(start.await(10, TimeUnit.SECONDS));
                try { scheme(line, "2027-01-01", null); return "OK"; }
                catch (SQLException conflict) { return conflict.getSQLState(); }
            }));
            assertTrue(ready.await(10, TimeUnit.SECONDS)); start.countDown();
            for (var task : tasks) outcomes.add(task.get(15, TimeUnit.SECONDS));
        }
        assertEquals(1, outcomes.stream().filter("OK"::equals).count());
        assertEquals(1, outcomes.stream().filter("23P01"::equals).count());
        assertEquals(1, count("SELECT count(*) FROM tuctuc.cuota_esquema WHERE linea_id=?", line));
    }

    private static UUID line() throws SQLException {
        UUID id = UUID.randomUUID();
        try (var connection = connect()) {
            execute(connection, "INSERT INTO tuctuc.linea(id,numero,propietario_id) VALUES(?,?,?)", id,
                    id.toString().replace("-", "").toUpperCase(java.util.Locale.ROOT), OWNER);
        }
        return id;
    }

    private static UUID scheme(UUID line, String start, String end) throws SQLException {
        UUID id = UUID.randomUUID();
        try (var connection = connect()) { execute(connection, insertSchemeSql(), id, line, LocalDate.parse(start), end == null ? null : LocalDate.parse(end), ACTOR); }
        return id;
    }

    private static UUID reason(String name) throws SQLException {
        UUID id = UUID.randomUUID();
        try (var connection = connect()) { execute(connection, "INSERT INTO tuctuc.motivo_no_entrega(id,nombre,exonera,cuenta_dia_trabajado) VALUES(?,?,true,false)", id, name); }
        return id;
    }

    private static String insertSchemeSql() {
        return "INSERT INTO tuctuc.cuota_esquema(id,linea_id,vigente_desde,vigente_hasta,registrado_por) VALUES(?,?,?,?,?)";
    }

    private static Flyway migrator(String target) {
        return Flyway.configure().dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .defaultSchema("tuctuc").locations("classpath:db/migration").target(target).cleanDisabled(true).load();
    }

    private static Connection connect() throws SQLException {
        return DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    }

    private static void execute(Connection connection, String sql, Object... values) throws SQLException {
        try (var statement = connection.prepareStatement(sql)) {
            for (int index = 0; index < values.length; index++) statement.setObject(index + 1, values[index]);
            statement.executeUpdate();
        }
    }

    private static int count(String sql, Object... values) throws SQLException {
        try (var connection = connect()) { return count(connection, sql, values); }
    }

    private static int count(Connection connection, String sql, Object... values) throws SQLException {
        try (var statement = connection.prepareStatement(sql)) {
            for (int index = 0; index < values.length; index++) statement.setObject(index + 1, values[index]);
            try (var result = statement.executeQuery()) { assertTrue(result.next()); return result.getInt(1); }
        }
    }

    private static void state(String state, String sql, Object... values) {
        assertEquals(state, assertThrows(SQLException.class, () -> {
            try (var connection = connect()) { execute(connection, sql, values); }
        }).getSQLState());
    }
}
