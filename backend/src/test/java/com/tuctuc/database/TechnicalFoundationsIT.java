package com.tuctuc.database;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Real PostgreSQL/Flyway checks, opt-in through the Maven integration profile. */
@Testcontainers
class TechnicalFoundationsIT {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    private static Flyway flyway;

    @BeforeAll
    static void migrate() {
        flyway = Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .defaultSchema("tuctuc")
                .locations("classpath:db/migration")
                .target("1")
                .cleanDisabled(true)
                .load();
        assertEquals(1, flyway.migrate().migrationsExecuted);
    }

    @Test
    void migrationValidatesAndReapplicationDoesNotChangeSchema() throws SQLException {
        flyway.validate();
        assertEquals(0, flyway.migrate().migrationsExecuted);
        try (var connection = connect(); var statement = connection.createStatement();
             var result = statement.executeQuery("""
                     SELECT table_name FROM information_schema.tables
                     WHERE table_schema = 'tuctuc' AND table_type = 'BASE TABLE'
                     ORDER BY table_name
                     """)) {
            var names = new java.util.ArrayList<String>();
            while (result.next()) {
                names.add(result.getString(1));
            }
            assertEquals(java.util.List.of("audit_log", "flyway_schema_history", "idempotency_record"), names);
        }
    }

    @Test
    void operationIdentityIsUniqueWithinActorAndAllowsIndependentActors() throws SQLException {
        var actor = UUID.randomUUID();
        var operation = UUID.randomUUID();
        insertReceipt(actor, operation, "a".repeat(64));
        var duplicate = assertThrows(SQLException.class,
                () -> insertReceipt(actor, operation, "a".repeat(64)));
        assertEquals("23505", duplicate.getSQLState());
        insertReceipt(UUID.randomUUID(), operation, "a".repeat(64));
    }

    @Test
    void concurrentClaimsCannotCreateDuplicateReceipts() throws Exception {
        var actor = UUID.randomUUID();
        var operation = UUID.randomUUID();
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        Callable<String> claim = () -> {
            ready.countDown();
            assertTrue(start.await(10, TimeUnit.SECONDS), "Concurrent claims were not released");
            try {
                insertReceipt(actor, operation, "d".repeat(64));
                return "INSERTED";
            } catch (SQLException failure) {
                return failure.getSQLState();
            }
        };
        try (var workers = Executors.newFixedThreadPool(2)) {
            var first = workers.submit(claim);
            var second = workers.submit(claim);
            assertTrue(ready.await(10, TimeUnit.SECONDS), "Both claims must reach the barrier");
            start.countDown();
            var results = java.util.List.of(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS));
            assertEquals(1L, results.stream().filter("INSERTED"::equals).count());
            assertEquals(1L, results.stream().filter("23505"::equals).count());
        } finally {
            start.countDown();
        }
    }

    @Test
    void rejectsInvalidHashAndNegativeVersion() throws SQLException {
        var invalidHash = assertThrows(SQLException.class,
                () -> insertReceipt(UUID.randomUUID(), UUID.randomUUID(), "invalid"));
        assertEquals("23514", invalidHash.getSQLState());
        try (var connection = connect(); var statement = connection.createStatement()) {
            var invalidVersion = assertThrows(SQLException.class, () -> statement.executeUpdate("""
                    INSERT INTO tuctuc.idempotency_record
                    (actor_id, operation_id, operation_type, request_hash, version)
                    VALUES ('019b1234-5678-7000-8000-000000000001',
                            '019b1234-5678-7000-8000-000000000002',
                            'test', repeat('a',64), -1)
                    """));
            assertEquals("23514", invalidVersion.getSQLState());
        }
    }

    @Test
    void completedReceiptRequiresConsistentResponseAndKeepsReplayResult() throws SQLException {
        var actor = UUID.randomUUID();
        var operation = UUID.randomUUID();
        insertReceipt(actor, operation, "b".repeat(64));
        try (var connection = connect()) {
            try (var invalid = connection.prepareStatement("""
                    UPDATE tuctuc.idempotency_record SET state = 'COMPLETED'
                    WHERE actor_id = ? AND operation_id = ?
                    """)) {
                invalid.setObject(1, actor);
                invalid.setObject(2, operation);
                assertEquals("23514", assertThrows(SQLException.class, invalid::executeUpdate).getSQLState());
            }
            try (var complete = connection.prepareStatement("""
                    UPDATE tuctuc.idempotency_record
                    SET state = 'COMPLETED', response_status = 201,
                        response_body = '{"confirmed":true}'::jsonb,
                        completed_at = CURRENT_TIMESTAMP, updated_at = CURRENT_TIMESTAMP, version = version + 1
                    WHERE actor_id = ? AND operation_id = ?
                    """)) {
                complete.setObject(1, actor);
                complete.setObject(2, operation);
                assertEquals(1, complete.executeUpdate());
            }
            try (var query = connection.prepareStatement("""
                    SELECT response_status, response_body ->> 'confirmed', version
                    FROM tuctuc.idempotency_record WHERE actor_id = ? AND operation_id = ?
                    """)) {
                query.setObject(1, actor);
                query.setObject(2, operation);
                try (var result = query.executeQuery()) {
                    assertTrue(result.next());
                    assertEquals(201, result.getInt(1));
                    assertEquals("true", result.getString(2));
                    assertEquals(1L, result.getLong(3));
                }
            }
        }
    }

    @Test
    void rollbackDoesNotLeaveAnOperationClaim() throws SQLException {
        var actor = UUID.randomUUID();
        var operation = UUID.randomUUID();
        try (var connection = connect()) {
            connection.setAutoCommit(false);
            insertReceipt(connection, actor, operation, "c".repeat(64));
            connection.rollback();
        }
        insertReceipt(actor, operation, "c".repeat(64));
    }

    @Test
    void auditHistoryRejectsUpdateDeleteAndTruncate() throws SQLException {
        var id = UUID.randomUUID();
        try (var connection = connect()) {
            try (var insert = connection.prepareStatement("""
                    INSERT INTO tuctuc.audit_log (id, entity_type, action, origin, trace_id)
                    VALUES (?, 'foundation', 'VERIFY', 'SYSTEM', ?)
                    """)) {
                insert.setObject(1, id);
                insert.setObject(2, UUID.randomUUID());
                assertEquals(1, insert.executeUpdate());
            }
            for (String sql : java.util.List.of(
                    "UPDATE tuctuc.audit_log SET action = 'CHANGED'",
                    "DELETE FROM tuctuc.audit_log",
                    "TRUNCATE tuctuc.audit_log")) {
                try (var statement = connection.createStatement()) {
                    assertEquals("55000", assertThrows(SQLException.class,
                            () -> statement.executeUpdate(sql)).getSQLState());
                }
            }
        }
    }

    @Test
    void authenticatedAuditOriginsRequireAnActor() throws SQLException {
        try (var connection = connect(); var insert = connection.prepareStatement("""
                INSERT INTO tuctuc.audit_log (id, entity_type, action, origin, trace_id)
                VALUES (?, 'foundation', 'VERIFY', 'WEB', ?)
                """)) {
            insert.setObject(1, UUID.randomUUID());
            insert.setObject(2, UUID.randomUUID());
            assertEquals("23514", assertThrows(SQLException.class, insert::executeUpdate).getSQLState());
        }
    }

    private static Connection connect() throws SQLException {
        return DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    }

    private static void insertReceipt(UUID actor, UUID operation, String hash) throws SQLException {
        try (var connection = connect()) {
            insertReceipt(connection, actor, operation, hash);
        }
    }

    private static void insertReceipt(Connection connection, UUID actor, UUID operation, String hash)
            throws SQLException {
        try (var statement = connection.prepareStatement("""
                INSERT INTO tuctuc.idempotency_record (actor_id, operation_id, operation_type, request_hash)
                VALUES (?, ?, 'FOUNDATION_TEST', ?)
                """)) {
            statement.setObject(1, actor);
            statement.setObject(2, operation);
            statement.setString(3, hash);
            statement.executeUpdate();
        }
    }
}
