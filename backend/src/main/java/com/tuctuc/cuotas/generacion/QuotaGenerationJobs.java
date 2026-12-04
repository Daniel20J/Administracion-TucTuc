package com.tuctuc.cuotas.generacion;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@Profile("!bootstrap")
@ConditionalOnWebApplication
@ConditionalOnProperty(name = "tuctuc.quotas.scheduler-enabled", havingValue = "true", matchIfMissing = true)
public class QuotaGenerationJobs {
    private static final Logger LOG = LoggerFactory.getLogger(QuotaGenerationJobs.class);
    private final QuotaGenerationService service;
    private final int batchSize;
    public QuotaGenerationJobs(QuotaGenerationService service, @Value("${tuctuc.quotas.recovery-batch-size:366}") int batchSize) {
        if (batchSize < 1 || batchSize > 366) throw new IllegalArgumentException("Quota recovery batch must be between1 and366");
        this.service = service; this.batchSize = batchSize;
    }
    @EventListener(ApplicationReadyEvent.class) public void startup() { recover(); }
    @Scheduled(cron = "${tuctuc.quotas.cron:0 5 0 * * *}", zone = "America/Guatemala") public void daily() { recover(); }
    @Scheduled(fixedDelayString = "${tuctuc.quotas.recovery-delay-ms:300000}", initialDelayString = "${tuctuc.quotas.recovery-delay-ms:300000}")
    public void catchUp() { recover(); }
    private void recover() {
        try { service.recover(batchSize); }
        catch (RuntimeException failure) {
            // Structured durable failure is recorded by the service. Never log SQL or private inputs.
            LOG.error("Quota recovery failed: {}", failure.getClass().getSimpleName());
        }
    }
}
