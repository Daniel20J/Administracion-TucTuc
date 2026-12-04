package com.tuctuc.auth;

import com.tuctuc.common.security.AccessActor;
import com.tuctuc.common.security.Role;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class AuthRepository {
    private final JdbcTemplate jdbc;
    public AuthRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public void createSession(UUID id, UUID userId, Instant now, Instant expires) {
        jdbc.update("INSERT INTO tuctuc.auth_session(id,usuario_id,created_at,expires_at) VALUES (?,?,?,?)",
                id, userId, ts(now), ts(expires));
    }

    public void createRefresh(UUID id, UUID sessionId, String hash, Instant now, Instant expires) {
        jdbc.update("""
                INSERT INTO tuctuc.auth_refresh_token(id,session_id,token_hash,created_at,expires_at)
                VALUES (?,?,?,?,?)
                """, id, sessionId, hash, ts(now), ts(expires));
    }

    public Optional<Session> session(UUID id, boolean lock) {
        return jdbc.query("SELECT id,usuario_id,expires_at,revoked_at FROM tuctuc.auth_session WHERE id=?"
                        + (lock ? " FOR UPDATE" : ""),
                (rs, row) -> new Session(rs.getObject("id", UUID.class), rs.getObject("usuario_id", UUID.class),
                        rs.getTimestamp("expires_at").toInstant(), instant(rs, "revoked_at")), id).stream().findFirst();
    }

    public Optional<Refresh> refreshByHash(String hash) {
        return jdbc.query("""
                SELECT id,session_id,expires_at,consumed_at FROM tuctuc.auth_refresh_token WHERE token_hash=?
                """, AuthRepository::refresh, hash).stream().findFirst();
    }

    public Optional<Refresh> lockRefresh(UUID id) {
        return jdbc.query("""
                SELECT id,session_id,expires_at,consumed_at FROM tuctuc.auth_refresh_token WHERE id=? FOR UPDATE
                """, AuthRepository::refresh, id).stream().findFirst();
    }

    public void consume(UUID token, UUID replacement, Instant now) {
        jdbc.update("UPDATE tuctuc.auth_refresh_token SET consumed_at=?,replaced_by=? WHERE id=? AND consumed_at IS NULL",
                ts(now), replacement, token);
    }

    public void revokeSession(UUID id, Instant now) {
        jdbc.update("UPDATE tuctuc.auth_session SET revoked_at=? WHERE id=? AND revoked_at IS NULL", ts(now), id);
    }

    public void revokeUser(UUID userId, Instant now) {
        jdbc.update("UPDATE tuctuc.auth_session SET revoked_at=? WHERE usuario_id=? AND revoked_at IS NULL", ts(now), userId);
    }

    public Optional<AccessActor> activeActor(UUID userId, UUID sessionId, long tokenVersion, Instant now) {
        return jdbc.query("""
                SELECT u.id,u.rol,s.id AS session_id FROM tuctuc.usuario u
                JOIN tuctuc.auth_session s ON s.usuario_id=u.id
                WHERE u.id=? AND s.id=? AND u.activo AND u.token_version=?
                    AND s.revoked_at IS NULL AND s.expires_at>?
                """, (rs, row) -> new AccessActor(rs.getObject("id", UUID.class),
                rs.getObject("session_id", UUID.class), Role.valueOf(rs.getString("rol"))),
                userId, sessionId, tokenVersion, ts(now)).stream().findFirst();
    }

    public int attempt(String bucket, Instant now, Instant threshold) {
        return jdbc.queryForObject("""
                INSERT INTO tuctuc.login_throttle(bucket_hash,window_started_at,attempts) VALUES (?,?,1)
                ON CONFLICT(bucket_hash) DO UPDATE SET
                  attempts=CASE WHEN login_throttle.window_started_at<=? THEN 1 ELSE login_throttle.attempts+1 END,
                  window_started_at=CASE WHEN login_throttle.window_started_at<=? THEN EXCLUDED.window_started_at
                                         ELSE login_throttle.window_started_at END
                RETURNING attempts
                """, Integer.class, bucket, ts(now), ts(threshold), ts(threshold));
    }

    public void clearAttempts(String bucket) { jdbc.update("DELETE FROM tuctuc.login_throttle WHERE bucket_hash=?", bucket); }

    private static Refresh refresh(ResultSet rs, int ignored) throws SQLException {
        return new Refresh(rs.getObject("id", UUID.class), rs.getObject("session_id", UUID.class),
                rs.getTimestamp("expires_at").toInstant(), instant(rs, "consumed_at"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        var value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }
    private static Timestamp ts(Instant value) { return Timestamp.from(value); }

    public record Session(UUID id, UUID userId, Instant expiresAt, Instant revokedAt) { }
    public record Refresh(UUID id, UUID sessionId, Instant expiresAt, Instant consumedAt) { }
}
