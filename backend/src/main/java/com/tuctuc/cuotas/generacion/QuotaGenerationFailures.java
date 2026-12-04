package com.tuctuc.cuotas.generacion;

import com.tuctuc.common.audit.AuditWriter;
import com.tuctuc.common.ids.UuidGenerator;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class QuotaGenerationFailures {
    private final JdbcTemplate jdbc;
    private final UuidGenerator ids;
    private final AuditWriter audit;
    private final Clock clock;
    public QuotaGenerationFailures(JdbcTemplate jdbc, UuidGenerator ids, AuditWriter audit, Clock clock) {
        this.jdbc = jdbc; this.ids = ids; this.audit = audit; this.clock = clock;
    }
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(LocalDate date, RuntimeException failure) {
        String code = failure.getClass().getSimpleName().replaceAll("[^A-Za-z0-9_]", "_");
        if (code.isBlank() || !Character.isLetter(code.charAt(0))) code = "GENERATION_FAILED";
        if (code.length() > 64) code = code.substring(0, 64);
        insert(date, code);
    }
    /** Date is the failed batch's upper bound, deliberately not a causal daily date. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void batchCommit(LocalDate until) { insert(until, "MANUAL_BATCH_COMMIT_FAILURE"); }

    /** A final batch resource/audit failure before commit has the same range-bound meaning. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void batchFailure(LocalDate until) { insert(until, "MANUAL_BATCH_FAILURE"); }

    private void insert(LocalDate date, String code) {
        var id = ids.newId(); var now = Timestamp.from(clock.instant());
        jdbc.update("""
                INSERT INTO tuctuc.cuota_generacion_ejecucion(id,fecha,estado,generadas,omitidas,no_evaluables,error_codigo,inicio,fin)
                VALUES (?,?,'FALLO',0,0,0,?,?,?)
                """, id, date, code, now, now);
        audit.recordSystem("cuota_generacion_ejecucion", id, "QUOTA_GENERATION_FAILED", 0L);
    }
}
