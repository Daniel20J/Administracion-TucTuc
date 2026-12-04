package com.tuctuc.cuotas.generacion;

import com.tuctuc.common.audit.AuditWriter;
import com.tuctuc.common.idempotency.IdempotencyService;
import com.tuctuc.common.ids.UuidGenerator;
import com.tuctuc.cuotas.QuotaScope;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Separate proxy lets the outer coordinator observe commit failures after rollback. */
@Service
public class QuotaGenerationManualTransaction {
    private final QuotaGenerationDay days;
    private final QuotaScope scope;
    private final JdbcTemplate jdbc;
    private final UuidGenerator ids;
    private final AuditWriter audit;
    private final IdempotencyService receipts;
    public QuotaGenerationManualTransaction(QuotaGenerationDay days, QuotaScope scope, JdbcTemplate jdbc,
                                            UuidGenerator ids, AuditWriter audit, IdempotencyService receipts) {
        this.days = days; this.scope = scope; this.jdbc = jdbc; this.ids = ids; this.audit = audit; this.receipts = receipts;
    }

    @Transactional
    public QuotaGenerationDtos.Result generate(UUID operation, QuotaGenerationDtos.Request request, QuotaGenerationDay.Attempt attempt) {
        var actor = scope.requireAdmin();
        UUID result = receipts.execute(actor.userId(), operation, "POST:/cuotas/generar", request, () -> {
            var cursor = days.lockedCursor(); scope.revalidateActor(actor); days.validateBatch(cursor, request.hasta());
            UUID id = ids.newId(); LocalDate first = null, last = null;
            int dates = 0, generated = 0, omitted = 0, unknown = 0;
            QuotaGenerationDtos.Day day;
            while ((day = days.runNext(request.hasta(), attempt)) != null) {
                if (first == null) first = day.fecha();
                last = day.fecha(); dates++; generated += day.generadas(); omitted += day.omitidas(); unknown += day.noEvaluables();
            }
            jdbc.update("""
                    INSERT INTO tuctuc.cuota_generacion_lote(id,desde,hasta,registrado_por,ultima_fecha,fechas_procesadas,generadas,omitidas,no_evaluables)
                    VALUES (?,?,?,?,?,?,?,?,?)
                    """, id, first, request.hasta(), actor.userId(), last, dates, generated, omitted, unknown);
            audit.record(actor.userId(), "cuota_generacion_lote", id, "QUOTA_RECOVERY_REQUESTED", 0L); return id;
        });
        // Receipt replay must not outlive an account revocation while it was waiting.
        days.lockedCursor(); scope.revalidateActor(actor);
        var response = result(result);
        // The transaction interceptor commits only after this method returns.
        // A later exception is a batch COMMIT failure, not a specific day's error.
        attempt.markBodyCompleted();
        return response;
    }

    @Transactional(readOnly = true)
    public QuotaGenerationDtos.Result result(UUID id) {
        scope.requireAdmin();
        return jdbc.query("""
                SELECT l.*,c.cobertura_desde FROM tuctuc.cuota_generacion_lote l
                CROSS JOIN tuctuc.cuota_generacion_cursor c WHERE c.proceso='CUOTAS_DIARIAS' AND l.id=?
                """, (row, index) -> {
            var coverage = row.getObject("cobertura_desde", OffsetDateTime.class).toInstant();
            return new QuotaGenerationDtos.Result(row.getObject("id", UUID.class), row.getObject("desde", LocalDate.class),
                    row.getObject("hasta", LocalDate.class), row.getInt("fechas_procesadas"), row.getInt("generadas"),
                    row.getInt("omitidas"), row.getInt("no_evaluables"), row.getObject("ultima_fecha", LocalDate.class),
                    coverage, QuotaGenerationDay.firstDate(coverage));
        }, id).stream().findFirst().orElseThrow(QuotaScope::missing);
    }
}
