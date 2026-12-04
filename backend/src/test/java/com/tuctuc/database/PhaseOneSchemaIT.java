package com.tuctuc.database;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Exercises the actual V1 -> V2 upgrade and constraints on PostgreSQL 16, never H2. */
@Testcontainers
class PhaseOneSchemaIT {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    private static final UUID ORIGINAL_AUDIT = UUID.randomUUID();
    private static final UUID ORIGINAL_ACTOR = UUID.randomUUID();
    private static final UUID ORIGINAL_OPERATION = UUID.randomUUID();
    private static final OffsetDateTime START = OffsetDateTime.parse("2026-01-01T00:00:00Z");
    private static Flyway flyway;

    @BeforeAll
    static void upgradeFromExistingFoundation() throws SQLException {
        assertEquals(1, migrator("1").migrate().migrationsExecuted);
        execute("""
                INSERT INTO tuctuc.audit_log (id, entity_type, action, origin, trace_id)
                VALUES (?, 'schema_upgrade', 'BEFORE_V2', 'SYSTEM', ?)
                """, ORIGINAL_AUDIT, UUID.randomUUID());
        execute("""
                INSERT INTO tuctuc.idempotency_record (actor_id, operation_id, operation_type, request_hash)
                VALUES (?, ?, 'FOUNDATION_RECEIPT', ?)
                """, ORIGINAL_ACTOR, ORIGINAL_OPERATION, "a".repeat(64));
        flyway = migrator("2");
        assertEquals(1, flyway.migrate().migrationsExecuted);
    }

    @Test
    void upgradePreservesFoundationDataAndCanBeValidatedAndRepeated() throws SQLException {
        flyway.validate();
        assertEquals(0, flyway.migrate().migrationsExecuted);
        assertEquals(1, count("SELECT count(*) FROM tuctuc.audit_log WHERE id = ?", ORIGINAL_AUDIT));
        assertEquals(1, count("SELECT count(*) FROM tuctuc.idempotency_record WHERE actor_id = ? AND operation_id = ?",
                ORIGINAL_ACTOR, ORIGINAL_OPERATION));
        assertEquals(2, count("SELECT count(*) FROM tuctuc.flyway_schema_history WHERE success AND version IS NOT NULL"));
        assertEquals(1, count("SELECT count(*) FROM pg_extension WHERE extname = 'btree_gist'"));
    }

    @Test
    void schemaContainsOnlyTheAgreedPhaseOneAndTechnicalTables() throws SQLException {
        var names = new HashSet<String>();
        try (var connection = connect(); var statement = connection.createStatement();
             var result = statement.executeQuery("""
                     SELECT table_name FROM information_schema.tables
                     WHERE table_schema = 'tuctuc' AND table_type = 'BASE TABLE'
                     """)) {
            while (result.next()) {
                names.add(result.getString(1));
            }
        }
        assertEquals(Set.of("audit_log", "idempotency_record", "flyway_schema_history",
                "usuario", "auth_session", "auth_refresh_token", "login_throttle", "propietario", "piloto",
                "linea", "tuc_tuc", "asignacion_piloto", "linea_tuc_tuc", "tuc_tuc_activacion_historial",
                "linea_estado_historial", "tarjeta_operaciones"), names);
        assertEquals(0, count("""
                SELECT count(*) FROM information_schema.columns
                WHERE table_schema = 'tuctuc' AND table_name = 'piloto' AND column_name = 'activo'
                """));
    }

    @Test
    void identitiesAreNormalizedAndUniqueAndUsernameCannotImpersonateEmail() throws SQLException {
        var suffix = UUID.randomUUID().toString().replace("-", "");
        insertUser(UUID.randomUUID(), "user_" + suffix, suffix + "@fixture.test", "ADMIN");
        assertSqlState("23505", () -> insertUser(UUID.randomUUID(), "user_" + suffix,
                "other_" + suffix + "@fixture.test", "ADMIN"));
        assertSqlState("23505", () -> insertUser(UUID.randomUUID(), "other_" + suffix,
                suffix + "@fixture.test", "ADMIN"));
        assertSqlState("23514", () -> insertUser(UUID.randomUUID(), "UpperCase", "valid@fixture.test", "ADMIN"));
        assertSqlState("23514", () -> insertUser(UUID.randomUUID(), "bad@email.test", "valid@fixture.test", "ADMIN"));
        assertSqlState("23514", () -> insertUser(UUID.randomUUID(), "valid_name", "Upper@fixture.test", "ADMIN"));
        assertSqlState("23514", () -> insertUser(UUID.randomUUID(), "valid_role", "role@fixture.test", "ROOT"));
    }

    @Test
    void profileForeignKeysAndUniqueAccountLinksProtectIdentity() throws SQLException {
        var user = createUser("PROPIETARIO");
        execute("INSERT INTO tuctuc.propietario (id,usuario_id,nombre) VALUES (?,?,'Propietario de prueba')",
                UUID.randomUUID(), user);
        assertSqlState("23505", () -> execute(
                "INSERT INTO tuctuc.propietario (id,usuario_id,nombre) VALUES (?,?,'Duplicado')", UUID.randomUUID(), user));
        assertSqlState("23503", () -> execute(
                "INSERT INTO tuctuc.propietario (id,usuario_id,nombre) VALUES (?,?,'Sin cuenta')",
                UUID.randomUUID(), UUID.randomUUID()));
        assertSqlState("23503", () -> execute("DELETE FROM tuctuc.usuario WHERE id = ?", user));
        assertSqlState("23514", () -> execute("UPDATE tuctuc.usuario SET token_version = -1 WHERE id = ?", user));
        assertSqlState("23514", () -> execute("UPDATE tuctuc.usuario SET version = -1 WHERE id = ?", user));
    }

    @Test
    void refreshRotationRetainsDigestsAndRejectsInvalidHashTimesAndSelfReplacement() throws SQLException {
        var user = createUser("ADMIN");
        var session = UUID.randomUUID();
        var first = UUID.randomUUID();
        var second = UUID.randomUUID();
        execute("INSERT INTO tuctuc.auth_session(id,usuario_id,created_at,expires_at) VALUES (?,?,?,?)",
                session, user, START, START.plusDays(7));
        insertToken(first, session, "b".repeat(64));
        insertToken(second, session, "c".repeat(64));
        execute("UPDATE tuctuc.auth_refresh_token SET consumed_at=?, replaced_by=? WHERE id=?",
                START.plusHours(1), second, first);
        assertEquals(2, count("SELECT count(*) FROM tuctuc.auth_refresh_token WHERE session_id=?", session));
        assertSqlState("23505", () -> insertToken(UUID.randomUUID(), session, "b".repeat(64)));
        assertSqlState("23514", () -> insertToken(UUID.randomUUID(), session, "not-a-sha256"));
        assertSqlState("23514", () -> execute(
                "UPDATE tuctuc.auth_refresh_token SET consumed_at=?,replaced_by=id WHERE id=?", START.plusHours(2), second));
        assertSqlState("23514", () -> execute(
                "UPDATE tuctuc.auth_refresh_token SET consumed_at=? WHERE id=?", START.plusDays(8), second));
        assertSqlState("23514", () -> execute(
                "INSERT INTO tuctuc.auth_session(id,usuario_id,created_at,expires_at) VALUES (?,?,?,?)",
                UUID.randomUUID(), user, START, START));
        assertSqlState("23514", () -> execute("""
                INSERT INTO tuctuc.login_throttle(bucket_hash,window_started_at,attempts) VALUES (?,?,-1)
                """, "d".repeat(64), START));
    }

    @Test
    void naturalFleetKeysAndPhysicalFieldsAreConstrained() throws SQLException {
        var fixture = fixture();
        assertSqlState("23505", () -> execute("""
                INSERT INTO tuctuc.linea(id,numero,propietario_id)
                SELECT ?,numero,propietario_id FROM tuctuc.linea WHERE id=?
                """, UUID.randomUUID(), fixture.lineOne()));
        assertSqlState("23505", () -> execute("""
                INSERT INTO tuctuc.tuc_tuc(id,placa,marca,modelo,anio,color,propietario_id)
                SELECT ?,placa,marca,modelo,anio,color,propietario_id FROM tuctuc.tuc_tuc WHERE id=?
                """, UUID.randomUUID(), fixture.vehicleOne()));
        assertSqlState("23514", () -> execute("UPDATE tuctuc.linea SET numero='lowercase' WHERE id=?", fixture.lineOne()));
        assertSqlState("23514", () -> execute("UPDATE tuctuc.linea SET causa_manual='RENTADA' WHERE id=?", fixture.lineOne()));
        assertSqlState("23514", () -> execute("UPDATE tuctuc.tuc_tuc SET anio=1800 WHERE id=?", fixture.vehicleOne()));
        assertSqlState("23514", () -> execute("UPDATE tuctuc.tuc_tuc SET marca=' ' WHERE id=?", fixture.vehicleOne()));
    }

    @Test
    void closedPilotPeriodsCannotOverlapByPilotOrLine() throws SQLException {
        var fixture = fixture();
        assignPilot(fixture, fixture.pilotOne(), fixture.lineOne(), START, START.plusDays(3));
        assertSqlState("23P01", () -> assignPilot(fixture, fixture.pilotOne(), fixture.lineTwo(),
                START.plusDays(1), START.plusDays(2)));
        assertSqlState("23P01", () -> assignPilot(fixture, fixture.pilotTwo(), fixture.lineOne(),
                START.plusDays(1), START.plusDays(2)));
        assignPilot(fixture, fixture.pilotOne(), fixture.lineTwo(), START.plusDays(3), START.plusDays(4));
    }

    @Test
    void closedVehiclePeriodsCannotOverlapByVehicleOrLineAndAdjacentPeriodsAreAllowed() throws SQLException {
        var fixture = fixture();
        assignVehicle(fixture, fixture.lineOne(), fixture.vehicleOne(), START, START.plusDays(3));
        assertSqlState("23P01", () -> assignVehicle(fixture, fixture.lineTwo(), fixture.vehicleOne(),
                START.plusDays(1), START.plusDays(2)));
        assertSqlState("23P01", () -> assignVehicle(fixture, fixture.lineOne(), fixture.vehicleTwo(),
                START.plusDays(1), START.plusDays(2)));
        assignVehicle(fixture, fixture.lineTwo(), fixture.vehicleOne(), START.plusDays(3), null);
        assertEquals(1, count("SELECT count(*) FROM tuctuc.linea_tuc_tuc WHERE tuc_tuc_id=? AND hasta IS NULL",
                fixture.vehicleOne()));
    }

    @Test
    void emptyReversedAndInfinitePeriodsAreRejected() throws SQLException {
        var fixture = fixture();
        assertSqlState("23514", () -> assignVehicle(fixture, fixture.lineOne(), fixture.vehicleOne(), START, START));
        assertSqlState("23514", () -> assignPilot(fixture, fixture.pilotOne(), fixture.lineOne(), START, START.minusDays(1)));
        assertSqlState("23514", () -> execute("""
                INSERT INTO tuctuc.linea_tuc_tuc(id,linea_id,tuc_tuc_id,desde,motivo,registrado_por)
                VALUES (?,?,?,'infinity','Prueba de integridad',?)
                """, UUID.randomUUID(), fixture.lineOne(), fixture.vehicleOne(), fixture.admin()));
    }

    @Test
    void concurrentVehicleAssignmentsCannotBothClaimTheSameVehicle() throws Exception {
        var fixture = fixture();
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        try (var workers = Executors.newFixedThreadPool(2)) {
            var first = workers.submit(claimVehicle(fixture, fixture.lineOne(), ready, start));
            var second = workers.submit(claimVehicle(fixture, fixture.lineTwo(), ready, start));
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            start.countDown();
            var results = List.of(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS));
            assertEquals(1L, results.stream().filter("INSERTED"::equals).count());
            assertEquals(1L, results.stream().filter(value -> Set.of("23P01", "23505").contains(value)).count());
        } finally {
            start.countDown();
        }
        assertEquals(1, count("SELECT count(*) FROM tuctuc.linea_tuc_tuc WHERE tuc_tuc_id=? AND hasta IS NULL",
                fixture.vehicleOne()));
    }

    @Test
    void activationAndStateHistoryProtectPeriodsAndActualPhaseOneCauses() throws SQLException {
        var fixture = fixture();
        execute("""
                INSERT INTO tuctuc.tuc_tuc_activacion_historial
                    (id,tuc_tuc_id,activo,desde,hasta,motivo,registrado_por)
                VALUES (?,?,true,?,?,'Alta',?)
                """, UUID.randomUUID(), fixture.vehicleOne(), START, START.plusDays(2), fixture.admin());
        assertSqlState("23P01", () -> execute("""
                INSERT INTO tuctuc.tuc_tuc_activacion_historial
                    (id,tuc_tuc_id,activo,desde,motivo,registrado_por)
                VALUES (?,?,false,?,'Inactivación',?)
                """, UUID.randomUUID(), fixture.vehicleOne(), START.plusDays(1), fixture.admin()));
        insertState(fixture, "SIN_VEHICULO", START, START.plusDays(2), "[\"SIN_VEHICULO\"]");
        assertSqlState("23P01", () -> insertState(fixture, "VARADO", START.plusDays(1), START.plusDays(3), "[]"));
        assertSqlState("23514", () -> insertState(fixture, "EN_TALLER", START.plusDays(2), null, "[]"));
        assertSqlState("23514", () -> insertState(fixture, "VARADO", START.plusDays(2), null, "{}"));
        insertState(fixture, "VARADO", START.plusDays(2), null, "[\"VARADO\"]");
    }

    @Test
    void municipalityCardsAreUniquePerAssignmentYearAndExpireOnDecember31() throws SQLException {
        var fixture = fixture();
        var assignment = assignVehicle(fixture, fixture.lineOne(), fixture.vehicleOne(), START, null);
        insertCard(assignment, fixture.admin(), "SAN_BENITO", "2026-12-31");
        insertCard(assignment, fixture.admin(), "FLORES", "2026-12-31");
        assertEquals(2, count("SELECT count(*) FROM tuctuc.tarjeta_operaciones WHERE linea_tuc_tuc_id=?", assignment));
        assertSqlState("23505", () -> insertCard(assignment, fixture.admin(), "SAN_BENITO", "2026-12-31"));
        var nextAssignment = assignVehicle(fixture, fixture.lineTwo(), fixture.vehicleTwo(), START, null);
        assertSqlState("23514", () -> insertCard(nextAssignment, fixture.admin(), "FLORES", "2026-12-30"));
        assertSqlState("23514", () -> insertCard(nextAssignment, fixture.admin(), "OTHER", "2026-12-31"));
        assertEquals(0, count("""
                SELECT count(*) FROM information_schema.columns WHERE table_schema='tuctuc'
                AND table_name='tarjeta_operaciones' AND column_name IN ('monto','costo')
                """));
    }

    @Test
    void failedCardCreationRollsBackAssignmentAndAllItsReceipts() throws SQLException {
        var fixture = fixture();
        var assignment = UUID.randomUUID();
        try (var connection = connect()) {
            connection.setAutoCommit(false);
            execute(connection, """
                    INSERT INTO tuctuc.linea_tuc_tuc(id,linea_id,tuc_tuc_id,desde,motivo,registrado_por)
                    VALUES (?,?,?,?,'Asignación transaccional',?)
                    """, assignment, fixture.lineOne(), fixture.vehicleOne(), START, fixture.admin());
            execute(connection, """
                    INSERT INTO tuctuc.tarjeta_operaciones
                    (id,linea_tuc_tuc_id,municipio,anio,fecha_vencimiento,registrado_por)
                    VALUES (?,?,'SAN_BENITO',2026,'2026-12-31',?)
                    """, UUID.randomUUID(), assignment, fixture.admin());
            assertSqlState("23514", () -> execute(connection, """
                    INSERT INTO tuctuc.tarjeta_operaciones
                    (id,linea_tuc_tuc_id,municipio,anio,fecha_vencimiento,registrado_por)
                    VALUES (?,?,'INVALID',2026,'2026-12-31',?)
                    """, UUID.randomUUID(), assignment, fixture.admin()));
            connection.rollback();
        }
        assertEquals(0, count("SELECT count(*) FROM tuctuc.linea_tuc_tuc WHERE id=?", assignment));
        assertEquals(0, count("SELECT count(*) FROM tuctuc.tarjeta_operaciones WHERE linea_tuc_tuc_id=?", assignment));
    }

    @Test
    void closingVehicleHistoryDoesNotCloseTheIndependentPilotAssignment() throws SQLException {
        var fixture = fixture();
        assignPilot(fixture, fixture.pilotOne(), fixture.lineOne(), START, null);
        var previous = assignVehicle(fixture, fixture.lineOne(), fixture.vehicleOne(), START, null);
        execute("UPDATE tuctuc.linea_tuc_tuc SET hasta=?,version=version+1 WHERE id=?", START.plusDays(1), previous);
        assignVehicle(fixture, fixture.lineOne(), fixture.vehicleTwo(), START.plusDays(1), null);
        assertEquals(1, count("SELECT count(*) FROM tuctuc.asignacion_piloto WHERE linea_id=? AND hasta IS NULL",
                fixture.lineOne()));
        assertEquals(2, count("SELECT count(*) FROM tuctuc.linea_tuc_tuc WHERE linea_id=?", fixture.lineOne()));
    }

    private static Callable<String> claimVehicle(Fixture fixture, UUID line,
                                                  CountDownLatch ready, CountDownLatch start) {
        return () -> {
            ready.countDown();
            assertTrue(start.await(10, TimeUnit.SECONDS));
            try {
                assignVehicle(fixture, line, fixture.vehicleOne(), START, null);
                return "INSERTED";
            } catch (SQLException failure) {
                return failure.getSQLState();
            }
        };
    }

    private static void insertState(Fixture fixture, String state, OffsetDateTime from,
                                    OffsetDateTime until, String causes) throws SQLException {
        execute("""
                INSERT INTO tuctuc.linea_estado_historial
                    (id,linea_id,estado,desde,hasta,motivo,causas_snapshot,registrado_por)
                VALUES (?,?,?,?,?,'Transición de prueba',?::jsonb,?)
                """, UUID.randomUUID(), fixture.lineOne(), state, from, until, causes, fixture.admin());
    }

    private static void insertToken(UUID id, UUID session, String hash) throws SQLException {
        execute("""
                INSERT INTO tuctuc.auth_refresh_token(id,session_id,token_hash,created_at,expires_at)
                VALUES (?,?,?,?,?)
                """, id, session, hash, START, START.plusDays(7));
    }

    private static void insertCard(UUID assignment, UUID actor, String municipality, String expiry) throws SQLException {
        execute("""
                INSERT INTO tuctuc.tarjeta_operaciones
                    (id,linea_tuc_tuc_id,municipio,anio,fecha_vencimiento,registrado_por)
                VALUES (?,?,?,2026,?::date,?)
                """, UUID.randomUUID(), assignment, municipality, expiry, actor);
    }

    private static void assignPilot(Fixture fixture, UUID pilot, UUID line,
                                    OffsetDateTime from, OffsetDateTime until) throws SQLException {
        execute("""
                INSERT INTO tuctuc.asignacion_piloto(id,piloto_id,linea_id,desde,hasta,motivo,registrado_por)
                VALUES (?,?,?,?,?,'Asignación de prueba',?)
                """, UUID.randomUUID(), pilot, line, from, until, fixture.admin());
    }

    private static UUID assignVehicle(Fixture fixture, UUID line, UUID vehicle,
                                      OffsetDateTime from, OffsetDateTime until) throws SQLException {
        var id = UUID.randomUUID();
        execute("""
                INSERT INTO tuctuc.linea_tuc_tuc(id,linea_id,tuc_tuc_id,desde,hasta,motivo,registrado_por)
                VALUES (?,?,?,?,?,'Asignación de prueba',?)
                """, id, line, vehicle, from, until, fixture.admin());
        return id;
    }

    private static Fixture fixture() throws SQLException {
        var admin = createUser("ADMIN");
        var ownerUser = createUser("PROPIETARIO");
        var owner = UUID.randomUUID();
        execute("INSERT INTO tuctuc.propietario(id,usuario_id,nombre) VALUES (?,?,'Propietario de prueba')", owner, ownerUser);
        return new Fixture(admin, owner, createPilot(), createPilot(), createLine(owner), createLine(owner),
                createVehicle(owner), createVehicle(owner));
    }

    private static UUID createUser(String role) throws SQLException {
        var id = UUID.randomUUID();
        var suffix = id.toString().replace("-", "");
        insertUser(id, "u" + suffix, suffix + "@fixture.test", role);
        return id;
    }

    private static void insertUser(UUID id, String username, String email, String role) throws SQLException {
        execute("""
                INSERT INTO tuctuc.usuario(id,username,email,password_hash,rol)
                VALUES (?,?,?,'encoded-fixture-not-used-for-auth',?)
                """, id, username, email, role);
    }

    private static UUID createPilot() throws SQLException {
        var id = UUID.randomUUID();
        execute("""
                INSERT INTO tuctuc.piloto(id,usuario_id,nombre,licencia,fecha_ingreso)
                VALUES (?,?,'Piloto de prueba',?,'2026-01-01')
                """, id, createUser("PILOTO"), id.toString());
        return id;
    }

    private static UUID createLine(UUID owner) throws SQLException {
        var id = UUID.randomUUID();
        execute("INSERT INTO tuctuc.linea(id,numero,propietario_id) VALUES (?,?,?)",
                id, id.toString().replace("-", "").toUpperCase(java.util.Locale.ROOT), owner);
        return id;
    }

    private static UUID createVehicle(UUID owner) throws SQLException {
        var id = UUID.randomUUID();
        execute("""
                INSERT INTO tuctuc.tuc_tuc(id,placa,marca,modelo,anio,color,propietario_id)
                VALUES (?,?,'Marca de prueba','Modelo de prueba',2026,'Blanco',?)
                """, id, id.toString().replace("-", "").substring(0, 16).toUpperCase(java.util.Locale.ROOT), owner);
        return id;
    }

    private static Flyway migrator(String target) {
        return Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .defaultSchema("tuctuc").locations("classpath:db/migration").target(target)
                .cleanDisabled(true).load();
    }

    private static Connection connect() throws SQLException {
        return DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    }

    private static void execute(String sql, Object... parameters) throws SQLException {
        try (var connection = connect()) {
            execute(connection, sql, parameters);
        }
    }

    private static void execute(Connection connection, String sql, Object... parameters) throws SQLException {
        try (var statement = connection.prepareStatement(sql)) {
            for (int i = 0; i < parameters.length; i++) {
                statement.setObject(i + 1, parameters[i]);
            }
            statement.executeUpdate();
        }
    }

    private static int count(String sql, Object... parameters) throws SQLException {
        try (var connection = connect(); var statement = connection.prepareStatement(sql)) {
            for (int i = 0; i < parameters.length; i++) {
                statement.setObject(i + 1, parameters[i]);
            }
            try (var result = statement.executeQuery()) {
                assertTrue(result.next());
                return result.getInt(1);
            }
        }
    }

    private static void assertSqlState(String state, SqlAction action) {
        assertEquals(state, assertThrows(SQLException.class, action::run).getSQLState());
    }

    @FunctionalInterface
    private interface SqlAction {
        void run() throws SQLException;
    }

    private record Fixture(UUID admin, UUID owner, UUID pilotOne, UUID pilotTwo, UUID lineOne,
                           UUID lineTwo, UUID vehicleOne, UUID vehicleTwo) { }
}
