package com.tuctuc.cuotas.consulta;

import com.tuctuc.common.api.ApiException;
import com.tuctuc.common.api.PageResponse;
import com.tuctuc.common.money.Amounts;
import com.tuctuc.cuotas.QuotaDto;
import com.tuctuc.cuotas.QuotaScope;
import com.tuctuc.lineas.FleetAccess;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Authorized reads only: opening a calendar never creates an obligation. */
@Service
@Transactional(readOnly = true)
public class QuotaQueries {
    private static final ZoneId GUATEMALA = ZoneId.of("America/Guatemala");
    private final JdbcTemplate jdbc;
    private final QuotaScope scope;
    private final Clock clock;
    public QuotaQueries(JdbcTemplate jdbc, QuotaScope scope, Clock clock) { this.jdbc = jdbc; this.scope = scope; this.clock = clock; }

    public QuotaDto requireDto(UUID id) {
        var args = new ArrayList<Object>();
        String clause = scope.quotaClause(scope.actor(), args, "q", "l"); args.add(id);
        return jdbc.query("SELECT q.*,responsible.nombre AS piloto_nombre FROM tuctuc.cuota_diaria q JOIN tuctuc.linea l ON l.id=q.linea_id JOIN tuctuc.piloto responsible ON responsible.id=q.piloto_id WHERE " + clause + " AND q.id=?",
                (row, index) -> quota(row), args.toArray()).stream().findFirst().orElseThrow(QuotaScope::missing);
    }

    /** Batch existence is checked by the operation service; read all authorized rows in one query. */
    public List<QuotaDto> exemptionBatch(UUID batchId) {
        var args = new ArrayList<Object>();
        String clause = scope.quotaClause(scope.requireWriter(), args, "q", "l"); args.add(batchId);
        return jdbc.query("""
                SELECT q.*,responsible.nombre AS piloto_nombre
                FROM tuctuc.cuota_diaria q
                JOIN tuctuc.cuota_exoneracion_lote batch ON batch.id=q.exoneracion_lote_id AND batch.linea_id=q.linea_id
                JOIN tuctuc.linea l ON l.id=q.linea_id
                JOIN tuctuc.piloto responsible ON responsible.id=q.piloto_id
                """ + " WHERE " + clause + " AND batch.id=? ORDER BY q.fecha,q.id",
                (row, index) -> quota(row), args.toArray());
    }

    public PageResponse<QuotaViews.Application> applications(UUID id, int page, int size) {
        FleetAccess.page(page, size); scope.requireQuota(id, scope.actor());
        long count = jdbc.queryForObject("SELECT count(*) FROM tuctuc.pago_cuota_aplicacion WHERE cuota_id=?", Long.class, id);
        var applications = jdbc.query("""
                SELECT a.id,a.pago_id,a.monto,a.origen,a.fecha_aplicacion,a.aplicado_en,p.estado AS estado_pago,p.fecha_pago,p.metodo
                FROM tuctuc.pago_cuota_aplicacion a JOIN tuctuc.pago_cuota p ON p.id=a.pago_id
                WHERE a.cuota_id=? ORDER BY a.aplicado_en,a.id LIMIT ? OFFSET ?
                """, (row, index) -> new QuotaViews.Application(row.getObject("id", UUID.class), row.getObject("pago_id", UUID.class),
                Amounts.format(row.getBigDecimal("monto")), row.getString("origen"), row.getObject("fecha_aplicacion", LocalDate.class),
                row.getObject("aplicado_en", OffsetDateTime.class).toInstant(), row.getString("estado_pago"),
                row.getObject("fecha_pago", LocalDate.class), row.getString("metodo")), id, size, (long) page * size);
        return PageResponse.of(applications, page, size, count);
    }

    public PageResponse<QuotaViews.Responsible> responsible(UUID line, String query, int page, int size) {
        FleetAccess.page(page, size); var actor = scope.actor(); scope.requireLine(line, actor);
        if (query != null && query.length() > 100) throw invalid("La búsqueda no puede exceder100 caracteres");
        var args = new ArrayList<Object>(); args.add(line); args.add(line); args.add(line);
        String where = """
                 WHERE (EXISTS(SELECT 1 FROM tuctuc.cuota_diaria q WHERE q.piloto_id=p.id AND q.linea_id=?)
                    OR EXISTS(SELECT 1 FROM tuctuc.pago_cuota receipt WHERE receipt.piloto_id=p.id AND receipt.linea_id=?)
                    OR EXISTS(SELECT 1 FROM tuctuc.asignacion_piloto ap JOIN tuctuc.usuario u ON u.id=p.usuario_id
                              WHERE ap.piloto_id=p.id AND ap.linea_id=? AND ap.hasta IS NULL AND u.activo))
                """;
        if (actor.role() == com.tuctuc.common.security.Role.PILOTO) { where += " AND p.usuario_id=?"; args.add(actor.userId()); }
        where += " AND strpos(lower(p.nombre),lower(?))>0"; args.add(query == null ? "" : query.trim());
        long count = jdbc.queryForObject("SELECT count(*) FROM tuctuc.piloto p" + where, Long.class, args.toArray());
        args.add(size); args.add((long) page * size);
        var rows = jdbc.query("SELECT p.id,p.nombre FROM tuctuc.piloto p" + where + " ORDER BY lower(p.nombre),p.id LIMIT ? OFFSET ?",
                (row, index) -> new QuotaViews.Responsible(row.getObject("id", UUID.class), row.getString("nombre")), args.toArray());
        return PageResponse.of(rows, page, size, count);
    }

    public PageResponse<QuotaDto> pending(UUID line, UUID pilot, int page, int size) {
        FleetAccess.page(page, size); var actor = scope.actor();
        if (line != null) scope.requireLine(line, actor);
        var args = new ArrayList<Object>();
        String where = " WHERE " + scope.quotaClause(actor, args, "q", "l") + " AND q.estado IN ('PENDIENTE','PARCIAL') AND q.fecha<=?";
        args.add(today());
        if (line != null) { where += " AND q.linea_id=?"; args.add(line); }
        if (pilot != null) { where += " AND q.piloto_id=?"; args.add(pilot); }
        String from = " FROM tuctuc.cuota_diaria q JOIN tuctuc.linea l ON l.id=q.linea_id JOIN tuctuc.piloto responsible ON responsible.id=q.piloto_id";
        long count = jdbc.queryForObject("SELECT count(*)" + from + where, Long.class, args.toArray());
        args.add(size); args.add((long) page * size);
        var items = jdbc.query("SELECT q.*,responsible.nombre AS piloto_nombre" + from + where + " ORDER BY q.fecha,q.id LIMIT ? OFFSET ?", (row, index) -> quota(row), args.toArray());
        return PageResponse.of(items, page, size, count);
    }

    public QuotaViews.Calendar calendar(UUID line, String month) {
        var ym = month(month); var actor = scope.actor(); scope.requireLine(line, actor);
        String number = jdbc.queryForObject("SELECT numero FROM tuctuc.linea WHERE id=?", String.class, line);
        var args = new ArrayList<Object>();
        String where = scope.quotaClause(actor, args, "q", "l");
        args.add(line); args.add(ym.atDay(1)); args.add(ym.atEndOfMonth()); args.add(today());
        var quotas = jdbc.query("SELECT q.*,responsible.nombre AS piloto_nombre FROM tuctuc.cuota_diaria q JOIN tuctuc.linea l ON l.id=q.linea_id JOIN tuctuc.piloto responsible ON responsible.id=q.piloto_id WHERE " + where
                + " AND q.linea_id=? AND q.fecha BETWEEN ? AND ? AND q.fecha<=? ORDER BY q.fecha,q.id", (row, index) -> quota(row), args.toArray());
        return calendar(line, number, ym, quotas);
    }

    public PageResponse<QuotaViews.FleetLine> fleet(String month, String query, int page, int size) {
        FleetAccess.page(page, size); var ym = month(month); var actor = scope.requireWriter();
        if (query != null && query.length() > 100) throw invalid("La búsqueda no puede exceder100 caracteres");
        var args = new ArrayList<Object>();
        String where = " WHERE " + scope.lineClause(actor, args, "l") + " AND strpos(lower(l.numero),lower(?))>0";
        args.add(query == null ? "" : query.trim());
        long count = jdbc.queryForObject("SELECT count(*) FROM tuctuc.linea l" + where, Long.class, args.toArray());
        args.add(size); args.add((long) page * size);
        var lines = jdbc.query("SELECT l.id,l.numero FROM tuctuc.linea l" + where + " ORDER BY l.numero,l.id LIMIT ? OFFSET ?",
                (row, index) -> new Line(row.getObject("id", UUID.class), row.getString("numero")), args.toArray());
        if (lines.isEmpty()) return PageResponse.of(List.of(), page, size, count);
        String placeholders = lines.stream().map(line -> "?").collect(Collectors.joining(","));
        var ids = lines.stream().map(Line::id).toList();
        var monthArgs = new ArrayList<Object>(ids); monthArgs.add(ym.atDay(1)); monthArgs.add(ym.atEndOfMonth()); monthArgs.add(today());
        var quotas = jdbc.query("SELECT q.*,responsible.nombre AS piloto_nombre FROM tuctuc.cuota_diaria q JOIN tuctuc.piloto responsible ON responsible.id=q.piloto_id WHERE q.linea_id IN (" + placeholders
                + ") AND q.fecha BETWEEN ? AND ? AND q.fecha<=? ORDER BY q.fecha,q.id", (row, index) -> quota(row), monthArgs.toArray());
        Map<UUID, List<QuotaDto>> byLine = quotas.stream().collect(Collectors.groupingBy(QuotaDto::lineaId));
        var debtArgs = new ArrayList<Object>(ids); debtArgs.add(today());
        Map<UUID, String> debt = new HashMap<>();
        jdbc.query("SELECT linea_id,sum(monto_exigible-monto_pagado) saldo FROM tuctuc.cuota_diaria WHERE linea_id IN ("
                + placeholders + ") AND estado IN ('PENDIENTE','PARCIAL') AND fecha<=? GROUP BY linea_id", row -> {
            debt.put(row.getObject("linea_id", UUID.class), Amounts.format(row.getBigDecimal("saldo")));
        }, debtArgs.toArray());
        var result = lines.stream().map(line -> {
            var calendar = calendar(line.id(), line.number(), ym, byLine.getOrDefault(line.id(), List.of()));
            return new QuotaViews.FleetLine(line.id(), line.number(), ym.toString(), today(), calendar.dias(), calendar.resumen(), debt.getOrDefault(line.id(), "0.00"));
        }).toList();
        return PageResponse.of(result, page, size, count);
    }

    private QuotaViews.Calendar calendar(UUID line, String number, YearMonth month, List<QuotaDto> quotas) {
        Map<LocalDate, QuotaDto> byDate = quotas.stream().collect(Collectors.toMap(QuotaDto::fecha, q -> q));
        var days = month.atDay(1).datesUntil(month.plusMonths(1).atDay(1)).map(date -> {
            var q = byDate.get(date);
            return q == null ? new QuotaViews.Day(date, null, "SIN_CUOTA", "0.00", "0.00", "0.00", "0.00", "0.00", null, null, null, null)
                    : new QuotaViews.Day(date, q.id(), q.estado(), q.montoEsperado(), q.montoExigible(), q.montoExonerado(), q.montoPagado(), q.saldo(), q.fechaCubierta(), q.motivo(), q.pilotoId(), q.pilotoNombre());
        }).toList();
        BigDecimal expected = Amounts.ZERO, collectible = Amounts.ZERO, paid = Amounts.ZERO, balance = Amounts.ZERO;
        for (var q : quotas) {
            expected = expected.add(new BigDecimal(q.montoEsperado())); collectible = collectible.add(new BigDecimal(q.montoExigible()));
            paid = paid.add(new BigDecimal(q.montoPagado())); balance = balance.add(new BigDecimal(q.saldo()));
        }
        var summary = new QuotaViews.Summary(Amounts.format(expected), Amounts.format(collectible), Amounts.format(expected.subtract(collectible)), Amounts.format(paid), Amounts.format(balance));
        return new QuotaViews.Calendar(line, number, month.toString(), today(), days, summary);
    }

    private static QuotaDto quota(ResultSet row) throws SQLException {
        BigDecimal expected = row.getBigDecimal("monto_esperado"), collectible = row.getBigDecimal("monto_exigible"), paid = row.getBigDecimal("monto_pagado");
        return new QuotaDto(row.getObject("id", UUID.class), row.getObject("linea_id", UUID.class), row.getObject("piloto_id", UUID.class),
                row.getObject("tuc_tuc_id", UUID.class), row.getObject("fecha", LocalDate.class), Amounts.format(expected), Amounts.format(collectible),
                Amounts.format(expected.subtract(collectible)), Amounts.format(paid), Amounts.format(collectible.subtract(paid)), row.getString("estado"),
                row.getObject("fecha_cubierta", LocalDate.class), row.getString("motivo_nombre"), row.getLong("version"), row.getString("piloto_nombre"));
    }
    private LocalDate today() { return LocalDate.now(clock.withZone(GUATEMALA)); }
    private YearMonth month(String value) {
        try {
            if (value == null) return YearMonth.now(clock.withZone(GUATEMALA));
            if (!value.matches("[0-9]{4}-(0[1-9]|1[0-2])")) throw new IllegalArgumentException();
            var result = YearMonth.parse(value); if (result.getYear() < 1) throw new IllegalArgumentException(); return result;
        } catch (RuntimeException invalid) { throw invalid("El mes debe tener formato AAAA-MM"); }
    }
    private static ApiException invalid(String text) { return new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", text); }
    private record Line(UUID id, String number) { }
}
