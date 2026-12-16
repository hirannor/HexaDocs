package io.github.hirannor.hexadocs.application.ingestionpipeline.service;

import io.github.hirannor.hexadocs.application.ingestionpipeline.usecase.StalledIngestionJobRecovering;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Triggers the stalled ingestion job recovery on a fixed delay. A failed run is logged, and the next run retries.
 */
@Component
class StalledIngestionJobRecoveryScheduler {

    private static final Logger LOGGER = LoggerFactory.getLogger(StalledIngestionJobRecoveryScheduler.class);

    private final StalledIngestionJobRecovering recovery;

    StalledIngestionJobRecoveryScheduler(final StalledIngestionJobRecovering recovery) {
        this.recovery = recovery;
    }

    @Scheduled(fixedDelayString = "${ingestion.recovery.scan-interval}",
            initialDelayString = "${ingestion.recovery.scan-interval}")
    void recover() {
        try {
            recovery.recoverStalled();
        } catch (final Exception e) {
            LOGGER.error("Stalled ingestion job recovery failed", e);
        }
    }
}
