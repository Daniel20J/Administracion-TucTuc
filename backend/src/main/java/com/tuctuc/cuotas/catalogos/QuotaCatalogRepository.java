package com.tuctuc.cuotas.catalogos;

import com.tuctuc.common.money.Amounts;
import com.tuctuc.common.security.AccessActor;
import com.tuctuc.common.security.Role;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class QuotaCatalogRepository {
    private final JdbcTemplate jdbc;
    public QuotaCatalogRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public void lockFleet() { jdbc.queryForList("SELECT pg_advisory_xact_lock(74012001)"); }

    public boolean lineVisible(UUID line, AccessActor actor, boolean lock) {
        String scope = switch (actor.role()) {
            case ADMIN -> "TRUE";
            case PROPIETARIO -> "EXISTS (SELECT 1 FROM tuctuc.propietario p WHERE p.id=l.propietario_id AND p.usuario_id=?)";
            case PILOTO -> "EXISTS (SELECT 1 FROM tuctuc.asignacion_piloto ap JOIN tuctuc.piloto p ON p.id=ap.piloto_id WHERE ap.linea_id=l.id AND ap.hasta IS NULL AND p.usuario_id=?)";
        };
        Object[] args = actor.role() == Role.ADMIN ? new Object[] { line } : new Object[] { line, actor.userId() };
        return !jdbc.queryForList("SELECT l.id FROM tuctuc.linea l WHERE l.id=? AND " + scope + (lock ? " FOR UPDATE OF l" : ""), args).isEmpty();
    }

    public List<QuotaCatalogDtos.Scheme> schemes(UUID line) {
        var rows = jdbc.query("SELECT * FROM tuctuc.cuota_esquema WHERE linea_id=? ORDER BY vigente_desde DESC,id DESC LIMIT 100",
                (row, index) -> schemeHeader(row), line);
        var days = schemeDays(rows.stream().map(SchemeHeader::id).toList());
        return rows.stream().map(row -> row.dto(days.getOrDefault(row.id(), List.of()))).toList();
    }

    public Optional<QuotaCatalogDtos.Scheme> scheme(UUID id, boolean lock) {
        var header = jdbc.query("SELECT * FROM tuctuc.cuota_esquema WHERE id=?" + (lock ? " FOR UPDATE" : ""),
                (row, index) -> schemeHeader(row), id).stream().findFirst();
        return header.map(row -> row.dto(schemeDays(List.of(id)).getOrDefault(id, List.of())));
    }

    private static SchemeHeader schemeHeader(ResultSet row) throws SQLException {
        return new SchemeHeader(row.getObject("id", UUID.class), row.getObject("linea_id", UUID.class),
                row.getObject("vigente_desde", LocalDate.class), row.getObject("vigente_hasta", LocalDate.class), row.getLong("version"));
    }

    /** Fetch all seven-day children in one bounded, parameterized query. */
    private Map<UUID, List<QuotaCatalogDtos.SchemeDay>> schemeDays(List<UUID> schemeIds) {
        Map<UUID, List<QuotaCatalogDtos.SchemeDay>> grouped = new HashMap<>();
        if (schemeIds.isEmpty()) return grouped;
        String placeholders = String.join(",", Collections.nCopies(schemeIds.size(), "?"));
        jdbc.query("SELECT esquema_id,dia_semana,monto FROM tuctuc.cuota_esquema_dia WHERE esquema_id IN (" + placeholders + ") ORDER BY esquema_id,dia_semana",
                row -> {
                    UUID scheme = row.getObject("esquema_id", UUID.class);
                    grouped.computeIfAbsent(scheme, ignored -> new ArrayList<>()).add(
                            new QuotaCatalogDtos.SchemeDay(row.getInt("dia_semana"), Amounts.format(row.getBigDecimal("monto"))));
                }, schemeIds.toArray());
        return grouped;
    }

    private record SchemeHeader(UUID id, UUID line, LocalDate from, LocalDate until, long version) {
        QuotaCatalogDtos.Scheme dto(List<QuotaCatalogDtos.SchemeDay> days) {
            return new QuotaCatalogDtos.Scheme(id, line, from, until, version, List.copyOf(days));
        }
    }

    public void insertScheme(UUID id, UUID line, QuotaCatalogDtos.CreateScheme request, UUID actor) {
        jdbc.update("INSERT INTO tuctuc.cuota_esquema(id,linea_id,vigente_desde,vigente_hasta,registrado_por) VALUES (?,?,?,?,?)",
                id, line, request.vigenteDesde(), request.vigenteHasta(), actor);
        for (var day : request.dias()) jdbc.update("INSERT INTO tuctuc.cuota_esquema_dia(esquema_id,dia_semana,monto) VALUES (?,?,?)",
                id, day.diaSemana(), Amounts.parseNonNegative(day.monto()));
    }

    public int closeScheme(UUID id, LocalDate until, long version) {
        return jdbc.update("UPDATE tuctuc.cuota_esquema SET vigente_hasta=?,updated_at=CURRENT_TIMESTAMP,version=version+1 WHERE id=? AND version=?", until, id, version);
    }

    public List<QuotaCatalogDtos.Reason> reasons(String q, Boolean active, Boolean exempts, int page, int size) {
        return jdbc.query("SELECT * FROM tuctuc.motivo_no_entrega WHERE strpos(lower(nombre),lower(?))>0 AND (?::boolean IS NULL OR activo=?) AND (?::boolean IS NULL OR exonera=?) ORDER BY lower(nombre),id LIMIT ? OFFSET ?",
                (row, index) -> reason(row), q, active, active, exempts, exempts, size, (long) page * size);
    }

    public long reasonCount(String q, Boolean active, Boolean exempts) {
        return jdbc.queryForObject("SELECT count(*) FROM tuctuc.motivo_no_entrega WHERE strpos(lower(nombre),lower(?))>0 AND (?::boolean IS NULL OR activo=?) AND (?::boolean IS NULL OR exonera=?)", Long.class, q, active, active, exempts, exempts);
    }

    public Optional<QuotaCatalogDtos.Reason> reason(UUID id, boolean lock) {
        return jdbc.query("SELECT * FROM tuctuc.motivo_no_entrega WHERE id=?" + (lock ? " FOR UPDATE" : ""),
                (row, index) -> reason(row), id).stream().findFirst();
    }

    private static QuotaCatalogDtos.Reason reason(ResultSet row) throws SQLException {
        return new QuotaCatalogDtos.Reason(row.getObject("id", UUID.class), row.getString("nombre"),
                row.getBoolean("exonera"), row.getBoolean("cuenta_dia_trabajado"), row.getBoolean("activo"), row.getLong("version"));
    }

    public void insertReason(UUID id, QuotaCatalogDtos.CreateReason request) {
        jdbc.update("INSERT INTO tuctuc.motivo_no_entrega(id,nombre,exonera,cuenta_dia_trabajado) VALUES (?,?,?,?)",
                id, request.nombre().trim(), request.exonera(), request.cuentaDiaTrabajado());
    }

    public int updateReason(UUID id, QuotaCatalogDtos.UpdateReason request) {
        return jdbc.update("UPDATE tuctuc.motivo_no_entrega SET nombre=?,exonera=?,cuenta_dia_trabajado=?,updated_at=CURRENT_TIMESTAMP,version=version+1 WHERE id=? AND version=?",
                request.nombre().trim(), request.exonera(), request.cuentaDiaTrabajado(), id, request.version());
    }

    public int activateReason(UUID id, boolean active, long version) {
        return jdbc.update("UPDATE tuctuc.motivo_no_entrega SET activo=?,updated_at=CURRENT_TIMESTAMP,version=version+1 WHERE id=? AND version=?", active, id, version);
    }
}
