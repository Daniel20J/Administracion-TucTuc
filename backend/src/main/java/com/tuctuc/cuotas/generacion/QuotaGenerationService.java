package com.tuctuc.cuotas.generacion;

import java.time.LocalDate;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** Coordinates proxies, so failure history is committed only after the failed transaction ends. */
@Service
public class QuotaGenerationService {
    private final QuotaGenerationDay days;
    private final QuotaGenerationManualTransaction manual;
    private final QuotaGenerationFailures failures;
    public QuotaGenerationService(QuotaGenerationDay days, QuotaGenerationManualTransaction manual, QuotaGenerationFailures failures) {
        this.days = days; this.manual = manual; this.failures = failures;
    }
    public QuotaGenerationDtos.Result generate(UUID operation, QuotaGenerationDtos.Request request) {
        var attempt = new QuotaGenerationDay.Attempt();
        try { return manual.generate(operation, request, attempt); }
        catch (RuntimeException failure) {
            if (failure instanceof QuotaGenerationFailure) record(attempt, failure);
            else if (attempt.date() != null) {
                try {
                    if (attempt.bodyCompleted()) failures.batchCommit(request.hasta());
                    else failures.batchFailure(request.hasta());
                } catch (RuntimeException recordingFailure) { failure.addSuppressed(recordingFailure); }
            }
            throw failure;
        }
    }
    public QuotaGenerationDtos.Result result(UUID id) { return manual.result(id); }
    public int recover(int maximumDates) {
        if (maximumDates < 1 || maximumDates > 366) throw new IllegalArgumentException("Quota recovery batch must be between1 and366");
        LocalDate until = days.latestDate(); int processed = 0;
        for (int index = 0; index < maximumDates; index++) {
            var attempt = new QuotaGenerationDay.Attempt();
            try {
                if (days.runNext(until, attempt) == null) return processed;
                processed++;
            } catch (RuntimeException failure) { record(attempt, failure); throw failure; }
        }
        return processed;
    }
    private void record(QuotaGenerationDay.Attempt attempt, RuntimeException failure) {
        if (attempt.date() == null) return;
        RuntimeException cause = failure instanceof QuotaGenerationFailure generated && generated.getCause() instanceof RuntimeException original ? original : failure;
        try { failures.record(attempt.date(), cause); }
        catch (RuntimeException recordingFailure) { failure.addSuppressed(recordingFailure); }
    }
}
