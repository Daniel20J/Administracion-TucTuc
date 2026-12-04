package com.tuctuc.usuarios;

import com.tuctuc.common.security.Role;
import com.tuctuc.common.security.UserSummary;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class UserRepository {
    private static final String COLUMNS = "id, username, email, password_hash, rol, activo, token_version, version";
    private static final RowMapper<Account> MAPPER = UserRepository::map;
    private final JdbcTemplate jdbc;

    public UserRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public Optional<Account> find(UUID id, boolean lock) {
        return jdbc.query("SELECT " + COLUMNS + " FROM tuctuc.usuario WHERE id=?" + (lock ? " FOR UPDATE" : ""),
                MAPPER, id).stream().findFirst();
    }

    public Optional<Account> forLogin(String identifier) {
        var column = identifier.contains("@") ? "email" : "username";
        return jdbc.query("SELECT " + COLUMNS + " FROM tuctuc.usuario WHERE " + column + "=? FOR UPDATE",
                MAPPER, normalize(identifier)).stream().findFirst();
    }

    public void insert(UUID id, String username, String email, String hash, Role role, Instant now) {
        jdbc.update("""
                INSERT INTO tuctuc.usuario
                    (id, username, email, password_hash, rol, activo, token_version, created_at, updated_at, version)
                VALUES (?, ?, ?, ?, ?, true, 0, ?, ?, 0)
                """, id, normalize(username), normalize(email), hash, role.name(), Timestamp.from(now), Timestamp.from(now));
    }

    public int update(UUID id, String username, String email, long version, Instant now) {
        return jdbc.update("""
                UPDATE tuctuc.usuario SET username=?, email=?, updated_at=?, version=version+1
                WHERE id=? AND version=?
                """, normalize(username), normalize(email), Timestamp.from(now), id, version);
    }

    public int setActive(UUID id, boolean active, long version, Instant now) {
        return jdbc.update("""
                UPDATE tuctuc.usuario SET activo=?, token_version=token_version+1,
                    updated_at=?, version=version+1 WHERE id=? AND version=?
                """, active, Timestamp.from(now), id, version);
    }

    public void password(UUID id, String hash, Instant now) {
        jdbc.update("""
                UPDATE tuctuc.usuario SET password_hash=?, token_version=token_version+1,
                    updated_at=?, version=version+1 WHERE id=?
                """, hash, Timestamp.from(now), id);
    }

    public void lockAdministration() {
        jdbc.queryForObject("SELECT pg_advisory_xact_lock(714038124)", Object.class);
    }

    public long activeAdmins() {
        return jdbc.queryForObject("SELECT count(*) FROM tuctuc.usuario WHERE rol='ADMIN' AND activo", Long.class);
    }

    public long allAdmins() {
        return jdbc.queryForObject("SELECT count(*) FROM tuctuc.usuario WHERE rol='ADMIN'", Long.class);
    }

    public List<UserSummary> list(String query, Role role, Boolean active, int page, int size) {
        return jdbc.query("SELECT " + COLUMNS + " FROM tuctuc.usuario WHERE " + filters()
                        + " ORDER BY username, id LIMIT ? OFFSET ?", MAPPER,
                query, query, role == null ? null : role.name(), role == null ? null : role.name(),
                active, active, size, (long) page * size).stream().map(Account::summary).toList();
    }

    public long count(String query, Role role, Boolean active) {
        return jdbc.queryForObject("SELECT count(*) FROM tuctuc.usuario WHERE " + filters(), Long.class,
                query, query, role == null ? null : role.name(), role == null ? null : role.name(), active, active);
    }

    private static String filters() {
        return "(username ILIKE ? OR email ILIKE ?) AND (?::text IS NULL OR rol=?) AND (?::boolean IS NULL OR activo=?)";
    }

    public static String normalize(String value) { return value.trim().toLowerCase(Locale.ROOT); }

    private static Account map(ResultSet rs, int ignored) throws SQLException {
        return new Account(rs.getObject("id", UUID.class), rs.getString("username"), rs.getString("email"),
                rs.getString("password_hash"), Role.valueOf(rs.getString("rol")), rs.getBoolean("activo"),
                rs.getLong("token_version"), rs.getLong("version"));
    }

    public record Account(UUID id, String username, String email, String passwordHash, Role role,
                          boolean active, long tokenVersion, long version) {
        public UserSummary summary() { return new UserSummary(id, username, email, role, active, version); }
        @Override public String toString() { return "Account[id=" + id + ", role=" + role + "]"; }
    }
}
