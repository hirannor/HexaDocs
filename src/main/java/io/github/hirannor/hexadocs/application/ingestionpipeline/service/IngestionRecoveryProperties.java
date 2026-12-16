package io.github.hirannor.hexadocs.application.ingestionpipeline.service;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Settings of the stalled ingestion job recovery.
 *
 * @param stallThreshold how long an unfinished job may go without a state change or recovery attempt before it is
 *                       stalled
 * @param scanInterval   the delay between recovery runs
 * @param maxAttempts    the number of re-drives per job before a stalled job is failed
 */
@ConfigurationProperties(prefix = "ingestion.recovery")
record IngestionRecoveryProperties(Duration stallThreshold, Duration scanInterval, int maxAttempts) {

    IngestionRecoveryProperties {
        requirePositive(stallThreshold, "stall-threshold");
        requirePositive(scanInterval, "scan-interval");

        if (maxAttempts < 1) {
            throw new IllegalArgumentException("ingestion.recovery.max-attempts must be at least 1");
        }
    }

    private static void requirePositive(final Duration value, final String name) {
        if (value == null || value.isZero() || value.isNegative()) {
            throw new IllegalArgumentException("ingestion.recovery." + name + " must be a positive duration");
        }
    }
}
