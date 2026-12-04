package com.tuctuc.database;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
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

/** Actual V2 -> V3 upgrade on a disposable PostgreSQL16 database. */
@Testcontainers
class UserActivityHistoryIT {
    @Container static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");
    private static final UUID EXISTING_ACTIVE = UUID.randomUUID();
    private static final UUID EXISTING_INACTIVE = UUID.randomUUID();
    private static final OffsetDateTime OLD_CREATED_AT = OffsetDateTime.parse("2020-01-01T00:00:00Z");
    private static OffsetDateTime beforeMigration;
    private static OffsetDateTime afterMigration;
    private static Flyway flyway;

    @BeforeAll static void migrateExistingUsers() throws SQLException {
        migrator("2").migrate();
        try (var connection = connect()) {
            insertUser(connection, EXISTING_ACTIVE, true, OLD_CREATED_AT);
            insertUser(connection, EXISTING_INACTIVE, false, OLD_CREATED_AT);
            beforeMigration = serverTime(connection);
        }
        flyway = migrator("3");
        assertEquals(1, flyway.migrate().migrationsExecuted);
        try (var connection = connect()) { afterMigration = serverTime(connection); }
    }

    @Test void migrationPreservesAccountsAndStartsAnHonestSharedBaseline() throws SQLException {
        flyway.validate();
        assertEquals(0, flyway.migrate().migrationsExecuted);
        var active = history(EXISTING_ACTIVE).getFirst();
        var inactive = history(EXISTING_INACTIVE).getFirst();
        assertEquals("BASELINE", active.origin());
        assertTrue(active.active()); assertFalse(inactive.active());
        assertEquals(active.from(), inactive.from());
        assertFalse(active.from().isBefore(beforeMigration));
        assertFalse(active.from().isAfter(afterMigration));
        assertTrue(active.from().isAfter(OLD_CREATED_AT));
        assertEquals(0, count("SELECT count(*) FROM tuctuc.usuario_estado_historial WHERE usuario_id=? AND desde<=?", EXISTING_ACTIVE, OLD_CREATED_AT));
        assertEquals(1, count("SELECT count(*) FROM tuctuc.usuario WHERE id=? AND activo AND created_at=?", EXISTING_ACTIVE, OLD_CREATED_AT));
    }

    @Test void everyNewAccountCapturesItsActualCreationCoverageWithoutCredentials() throws SQLException {
        UUID user = newUser(true);
        var rows = history(user);
        assertEquals(1, rows.size()); assertTrue(rows.getFirst().active());
        assertEquals("CREACION", rows.getFirst().origin()); assertNull(rows.getFirst().until());
        assertEquals(0, count("""
                SELECT count(*) FROM information_schema.columns
                WHERE table_schema='tuctuc' AND table_name='usuario_estado_historial'
                AND (column_name ILIKE '%password%' OR column_name ILIKE '%token%' OR column_name='email')
                """));
    }

    @Test void changesProduceContiguousNonemptyIntervalsEvenWithinOneTransaction() throws SQLException {
        UUID user = newUser(true);
        try (var connection = connect()) {
            connection.setAutoCommit(false);
            execute(connection, "UPDATE tuctuc.usuario SET activo=false WHERE id=?", user);
            execute(connection, "UPDATE tuctuc.usuario SET activo=true WHERE id=?", user);
            connection.commit();
        }
        var rows = history(user);
        assertEquals(3, rows.size());
        assertTrue(rows.get(0).active()); assertFalse(rows.get(1).active()); assertTrue(rows.get(2).active());
        for (int index = 0; index < 2; index++) {
            assertTrue(rows.get(index).until().isAfter(rows.get(index).from()));
            assertEquals(rows.get(index).until(), rows.get(index + 1).from());
            assertEquals("CAMBIO", rows.get(index + 1).origin());
        }
        assertNull(rows.get(2).until());
        // Half-open boundary belongs exclusively to the new state.
        assertEquals(1, count("""
                SELECT count(*) FROM tuctuc.usuario_estado_historial
                WHERE usuario_id=? AND NOT activo AND desde<=? AND (hasta IS NULL OR hasta>?)
                """, user, rows.get(1).from(), rows.get(1).from()));
    }

    @Test void writingTheSameValueOrUpdatingIdentityDoesNotAddAnInterval() throws SQLException {
        UUID user = newUser(true);
        try (var connection = connect()) {
            execute(connection, "UPDATE tuctuc.usuario SET activo=true WHERE id=?", user);
            execute(connection, "UPDATE tuctuc.usuario SET token_version=token_version+1 WHERE id=?", user);
        }
        assertEquals(1, history(user).size());
    }

    @Test void rollbackRevertsAccountAndTimelineTogether() throws SQLException {
        UUID user = newUser(true);
        var original = history(user);
        try (var connection = connect()) {
            connection.setAutoCommit(false);
            execute(connection, "UPDATE tuctuc.usuario SET activo=false WHERE id=?", user);
            assertEquals(2, count(connection, "SELECT count(*) FROM tuctuc.usuario_estado_historial WHERE usuario_id=?", user));
            connection.rollback();
        }
        assertEquals(original, history(user));
        assertEquals(1, count("SELECT count(*) FROM tuctuc.usuario WHERE id=? AND activo", user));
        UUID rolledBack = UUID.randomUUID();
        try (var connection = connect()) {
            connection.setAutoCommit(false);
            insertUser(connection, rolledBack, true, OLD_CREATED_AT);
            connection.rollback();
        }
        assertEquals(0, history(rolledBack).size());
    }

    @Test void directInsertEditCloseAndDeleteOfHistoryAreRejected() throws SQLException {
        UUID user = newUser(true);
        for (String sql : List.of(
                "UPDATE tuctuc.usuario_estado_historial SET activo=false WHERE usuario_id=?",
                "UPDATE tuctuc.usuario_estado_historial SET hasta=clock_timestamp() WHERE usuario_id=?",
                "DELETE FROM tuctuc.usuario_estado_historial WHERE usuario_id=?",
                "INSERT INTO tuctuc.usuario_estado_historial(usuario_id,activo,desde,origen) VALUES (?,true,clock_timestamp(),'CAMBIO')")) {
            try (var connection = connect()) {
                assertEquals("55000", assertThrows(SQLException.class, () -> execute(connection, sql, user)).getSQLState());
            }
        }
        assertEquals(1, history(user).size()); assertNull(history(user).getFirst().until());
    }

    @Test void exclusionRejectsAnOverlappingIntervalEvenFromANestedSchemaTrigger() throws SQLException {
        // The fixture installs a trigger only inside this disposable database
        // transaction. It models a programming defect; no protection is disabled.
        try (var connection = connect()) {
            connection.setAutoCommit(false);
            try {
                execute(connection, """
                        CREATE FUNCTION tuctuc.test_overlapping_user_history() RETURNS trigger
                        LANGUAGE plpgsql AS $test$ BEGIN
                            INSERT INTO tuctuc.usuario_estado_historial(usuario_id,activo,desde,hasta,origen)
                            VALUES(NEW.id,false,clock_timestamp(),clock_timestamp()+interval '1 day','CAMBIO');
                            RETURN NEW;
                        END; $test$
                        """);
                execute(connection, """
                        CREATE TRIGGER zz_test_overlapping_user_history AFTER INSERT ON tuctuc.usuario
                        FOR EACH ROW EXECUTE FUNCTION tuctuc.test_overlapping_user_history()
                        """);
                assertEquals("23P01", assertThrows(SQLException.class,
                        () -> insertUser(connection, UUID.randomUUID(), true, OLD_CREATED_AT)).getSQLState());
            } finally { connection.rollback(); }
        }
    }

    @Test void simultaneousAccountChangesSerializeWithoutOverlapsOrMultipleCurrentRows() throws Exception {
        UUID user = newUser(true);
        var ready = new CountDownLatch(2); var start = new CountDownLatch(1);
        try (var workers = Executors.newFixedThreadPool(2)) {
            var tasks = new ArrayList<java.util.concurrent.Future<Void>>();
            for (int index = 0; index < 2; index++) tasks.add(workers.submit(() -> {
                ready.countDown(); assertTrue(start.await(10, TimeUnit.SECONDS));
                try (var connection = connect()) { execute(connection, "UPDATE tuctuc.usuario SET activo=NOT activo WHERE id=?", user); }
                return null;
            }));
            assertTrue(ready.await(10, TimeUnit.SECONDS)); start.countDown();
            for (var task : tasks) task.get(15, TimeUnit.SECONDS);
        }
        var rows = history(user); assertEquals(3, rows.size());
        assertTrue(rows.getLast().active()); assertNull(rows.getLast().until());
        assertEquals(1, count("SELECT count(*) FROM tuctuc.usuario_estado_historial WHERE usuario_id=? AND hasta IS NULL", user));
        for (int index = 0; index < rows.size() - 1; index++) assertEquals(rows.get(index).until(), rows.get(index + 1).from());
    }

    private static UUID newUser(boolean active) throws SQLException {
        UUID id = UUID.randomUUID();
        try (var connection = connect()) { insertUser(connection, id, active, OLD_CREATED_AT); }
        return id;
    }

    private static void insertUser(Connection connection, UUID id, boolean active, OffsetDateTime createdAt) throws SQLException {
        var suffix = id.toString().replace("-", "");
        execute(connection, """
                INSERT INTO tuctuc.usuario(id,username,email,password_hash,rol,activo,created_at)
                VALUES(?,?,?,'hash-for-schema-test-only','PILOTO',?,?)
                """, id, "history_" + suffix, suffix + "@fixture.test", active, createdAt);
    }

    private static List<Interval> history(UUID user) throws SQLException {
        var rows = new ArrayList<Interval>();
        try (var connection = connect(); var statement = connection.prepareStatement("""
                SELECT activo,desde,hasta,origen FROM tuctuc.usuario_estado_historial
                WHERE usuario_id=? ORDER BY desde
                """)) {
            statement.setObject(1, user);
            try (var result = statement.executeQuery()) {
                while (result.next()) rows.add(new Interval(result.getBoolean(1), result.getObject(2, OffsetDateTime.class),
                        result.getObject(3, OffsetDateTime.class), result.getString(4)));
            }
        }
        return rows;
    }

    private static OffsetDateTime serverTime(Connection connection) throws SQLException {
        try (var statement = connection.createStatement(); var result = statement.executeQuery("SELECT clock_timestamp()")) {
            assertTrue(result.next()); return result.getObject(1, OffsetDateTime.class);
        }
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

    private record Interval(boolean active, OffsetDateTime from, OffsetDateTime until, String origin) { }
}
