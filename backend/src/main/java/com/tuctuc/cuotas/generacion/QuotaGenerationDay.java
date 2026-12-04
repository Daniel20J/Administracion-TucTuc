package com.tuctuc.cuotas.generacion;

import com.tuctuc.common.api.ApiException;
import com.tuctuc.common.audit.AuditWriter;
import com.tuctuc.common.ids.UuidGenerator;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** One date is atomic. A manual batch can join this transaction; jobs call it separately per day. */
@Service
public class QuotaGenerationDay {
    public static final ZoneId GUATEMALA = ZoneId.of("America/Guatemala");
    public static final LocalTime CUTOFF = LocalTime.of(0, 5);
    private static final String PROCESS = "CUOTAS_DIARIAS";
    private final JdbcTemplate jdbc;
    private final UuidGenerator ids;
    private final AuditWriter audit;
    private final Clock clock;

    public QuotaGenerationDay(JdbcTemplate jdbc, UuidGenerator ids, AuditWriter audit, Clock clock) {
        this.jdbc = jdbc; this.ids = ids; this.audit = audit; this.clock = clock;
    }

    public LocalDate latestDate() {
        var now = clock.instant().atZone(GUATEMALA);
        return now.toLocalTime().isBefore(CUTOFF) ? now.toLocalDate().minusDays(1) : now.toLocalDate();
    }
    public static Instant cutoff(LocalDate date) { return date.atTime(CUTOFF).atZone(GUATEMALA).toInstant(); }
    public static LocalDate firstDate(Instant coverage) {
        var date = coverage.atZone(GUATEMALA).toLocalDate();
        return coverage.isAfter(cutoff(date)) ? date.plusDays(1) : date;
    }

    public void validateUntil(LocalDate until) {
        if (until == null || until.isAfter(latestDate())) throw new ApiException(HttpStatus.BAD_REQUEST,
                "INVALID_GENERATION_DATE", "Sólo se pueden generar fechas cuyo corte de las00:05 ya ocurrió en Guatemala");
    }

    @Transactional
    public Cursor lockedCursor() {
        lock();
        return jdbc.query("SELECT cobertura_desde,ultima_fecha FROM tuctuc.cuota_generacion_cursor WHERE proceso=? FOR UPDATE",
                (row, index) -> new Cursor(row.getObject("cobertura_desde", OffsetDateTime.class).toInstant(),
                        row.getObject("ultima_fecha", LocalDate.class)), PROCESS).stream().findFirst()
                .orElseThrow(() -> new IllegalStateException("Missing quota generation cursor"));
    }

    @Transactional
    public QuotaGenerationDtos.Day runNext(LocalDate until) {
        return runNext(until, new Attempt());
    }

    @Transactional
    public QuotaGenerationDtos.Day runNext(LocalDate until, Attempt attempt) {
        validateUntil(until);
        var cursor = lockedCursor();
        var date = cursor.next();
        if (date.isAfter(until)) return null;
        attempt.date = date;
        try { return process(date); }
        catch (RuntimeException failure) { throw new QuotaGenerationFailure(date, failure); }
    }

    public void validateBatch(Cursor cursor, LocalDate until) {
        validateUntil(until);
        if (ChronoUnit.DAYS.between(cursor.next(), until) >= 366) throw new ApiException(HttpStatus.BAD_REQUEST,
                "GENERATION_RANGE_TOO_LARGE", "La recuperación manual admite como máximo366 fechas por operación");
    }

    private QuotaGenerationDtos.Day process(LocalDate date) {
        Instant started = clock.instant(); Instant cut = cutoff(date);
        // Account activation does not take the fleet advisory lock. Wait for any
        // in-flight pilot-account update before reading its committed timeline.
        // Only pilot rows are locked, in a stable order; never lock ADMIN rows
        // here, which would invert the administration/fleet lock order.
        jdbc.queryForList("""
                SELECT u.id FROM tuctuc.usuario u
                WHERE u.rol='PILOTO' AND EXISTS(SELECT 1 FROM tuctuc.piloto p WHERE p.usuario_id=u.id)
                ORDER BY u.id FOR UPDATE OF u
                """);
        int generated = 0, omitted = 0, unknown = 0;
        for (var line : candidates(date, cut)) {
            if (line.pilotAssignment() == null || line.vehicleAssignment() == null || line.scheme() == null) { omitted++; continue; }
            if (line.amount() == null) throw new IllegalStateException("Incomplete weekly quota scheme");
            if (line.amount().signum() == 0) { omitted++; continue; }
            if (line.pilotActive() == null || line.vehicleActive() == null) { unknown++; continue; }
            if (!line.pilotActive() || !line.vehicleActive()) { omitted++; continue; }
            UUID id = ids.newId();
            int inserted = jdbc.update("""
                    INSERT INTO tuctuc.cuota_diaria(id,linea_id,piloto_id,tuc_tuc_id,asignacion_piloto_id,
                        linea_tuc_tuc_id,esquema_id,fecha,corte_at,monto_esperado,monto_exigible)
                    VALUES (?,?,?,?,?,?,?,?,?,?,?) ON CONFLICT (linea_id,fecha) DO NOTHING
                    """, id, line.id(), line.pilot(), line.vehicle(), line.pilotAssignment(), line.vehicleAssignment(),
                    line.scheme(), date, Timestamp.from(cut), line.amount(), line.amount());
            if (inserted == 1) { generated++; audit.recordSystem("cuota_diaria", id, "DAILY_QUOTA_GENERATED", 0L); }
            else omitted++;
        }
        UUID execution = ids.newId();
        jdbc.update("""
                INSERT INTO tuctuc.cuota_generacion_ejecucion(id,fecha,estado,generadas,omitidas,no_evaluables,inicio,fin)
                VALUES (?,?,'EXITO',?,?,?,?,?)
                """, execution, date, generated, omitted, unknown, Timestamp.from(started), Timestamp.from(clock.instant()));
        jdbc.update("UPDATE tuctuc.cuota_generacion_cursor SET ultima_fecha=?,updated_at=CURRENT_TIMESTAMP,version=version+1 WHERE proceso=?",
                date, PROCESS);
        audit.recordSystem("cuota_generacion_ejecucion", execution, "QUOTA_DAY_PROCESSED", 0L);
        return new QuotaGenerationDtos.Day(execution, date, generated, omitted, unknown);
    }

    private List<Candidate> candidates(LocalDate date, Instant cut) {
        return jdbc.query("""
                SELECT l.id,ap.id AS pilot_assignment,ap.piloto_id,lv.id AS vehicle_assignment,lv.tuc_tuc_id,
                       uh.activo AS pilot_active,vh.activo AS vehicle_active,s.id AS scheme_id,d.monto
                FROM tuctuc.linea l
                LEFT JOIN tuctuc.asignacion_piloto ap ON ap.linea_id=l.id AND ap.desde<=? AND (ap.hasta IS NULL OR ap.hasta>?)
                LEFT JOIN tuctuc.piloto p ON p.id=ap.piloto_id
                LEFT JOIN tuctuc.usuario_estado_historial uh ON uh.usuario_id=p.usuario_id AND uh.desde<=? AND (uh.hasta IS NULL OR uh.hasta>?)
                LEFT JOIN tuctuc.linea_tuc_tuc lv ON lv.linea_id=l.id AND lv.desde<=? AND (lv.hasta IS NULL OR lv.hasta>?)
                LEFT JOIN tuctuc.tuc_tuc_activacion_historial vh ON vh.tuc_tuc_id=lv.tuc_tuc_id AND vh.desde<=? AND (vh.hasta IS NULL OR vh.hasta>?)
                LEFT JOIN tuctuc.cuota_esquema s ON s.linea_id=l.id AND s.vigente_desde<=? AND (s.vigente_hasta IS NULL OR s.vigente_hasta>=?)
                LEFT JOIN tuctuc.cuota_esquema_dia d ON d.esquema_id=s.id AND d.dia_semana=?
                WHERE l.created_at<=? ORDER BY l.id
                """, (row, index) -> new Candidate(row.getObject("id", UUID.class), row.getObject("piloto_id", UUID.class),
                row.getObject("tuc_tuc_id", UUID.class), row.getObject("pilot_assignment", UUID.class),
                row.getObject("vehicle_assignment", UUID.class), row.getObject("scheme_id", UUID.class),
                row.getObject("pilot_active", Boolean.class), row.getObject("vehicle_active", Boolean.class), row.getBigDecimal("monto")),
                Timestamp.from(cut), Timestamp.from(cut), Timestamp.from(cut), Timestamp.from(cut), Timestamp.from(cut), Timestamp.from(cut),
                Timestamp.from(cut), Timestamp.from(cut), date, date, date.getDayOfWeek().getValue(), Timestamp.from(cut));
    }
    private void lock() { jdbc.queryForList("SELECT pg_advisory_xact_lock(74012001)"); }
    public record Cursor(Instant coverage, LocalDate last) { public LocalDate next() { return last == null ? firstDate(coverage) : last.plusDays(1); } }
    public static final class Attempt {
        private LocalDate date;
        private boolean bodyCompleted;
        public LocalDate date() { return date; }
        public boolean bodyCompleted() { return bodyCompleted; }
        public void markBodyCompleted() { bodyCompleted = true; }
    }
    private record Candidate(UUID id, UUID pilot, UUID vehicle, UUID pilotAssignment, UUID vehicleAssignment,
                             UUID scheme, Boolean pilotActive, Boolean vehicleActive, BigDecimal amount) { }
}
