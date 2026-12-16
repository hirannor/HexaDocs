package io.github.hirannor.hexadocs.application.ingestionpipeline.service;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class IngestionRecoveryPropertiesTest {

    private static final Duration THRESHOLD = Duration.ofMinutes(30);
    private static final Duration INTERVAL = Duration.ofMinutes(1);

    @Test
    void acceptsValidSettings() {
        final IngestionRecoveryProperties properties = new IngestionRecoveryProperties(THRESHOLD, INTERVAL, 1);

        assertThat(properties.maxAttempts()).isEqualTo(1);
    }

    @Test
    void rejectsMissingOrNonPositiveDurations() {
        assertThatThrownBy(() -> new IngestionRecoveryProperties(null, INTERVAL, 3))
                .hasMessageContaining("stall-threshold");
        assertThatThrownBy(() -> new IngestionRecoveryProperties(Duration.ZERO, INTERVAL, 3))
                .hasMessageContaining("stall-threshold");
        assertThatThrownBy(() -> new IngestionRecoveryProperties(THRESHOLD, Duration.ofSeconds(-1), 3))
                .hasMessageContaining("scan-interval");
    }

    @Test
    void rejectsFewerThanOneAttempt() {
        assertThatThrownBy(() -> new IngestionRecoveryProperties(THRESHOLD, INTERVAL, 0))
                .hasMessageContaining("max-attempts");
    }
}
