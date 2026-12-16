package io.github.hirannor.hexadocs.adapter.messaging.eventbus.rabbit;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OutboxConfigurationPropertiesTest {

    private final OutboxConfigurationProperties.Backoff backoff =
            new OutboxConfigurationProperties.Backoff(Duration.ofSeconds(2), 2.0, Duration.ofMinutes(5));

    @Test
    void backoffGrowsExponentiallyFromTheInitialDelay() {
        assertThat(backoff.delayAfter(1)).isEqualTo(Duration.ofSeconds(2));
        assertThat(backoff.delayAfter(2)).isEqualTo(Duration.ofSeconds(4));
        assertThat(backoff.delayAfter(3)).isEqualTo(Duration.ofSeconds(8));
    }

    @Test
    void backoffIsCappedAtTheMaximumDelay() {
        assertThat(backoff.delayAfter(8)).isEqualTo(Duration.ofSeconds(256));
        assertThat(backoff.delayAfter(9)).isEqualTo(Duration.ofMinutes(5));
        assertThat(backoff.delayAfter(10_000)).isEqualTo(Duration.ofMinutes(5));
    }

    @Test
    void invalidSettingsAreRejected() {
        assertThatThrownBy(() -> new OutboxConfigurationProperties.Relay(Duration.ofSeconds(1), 0, Duration.ofSeconds(5)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new OutboxConfigurationProperties.Relay(Duration.ZERO, 10, Duration.ofSeconds(5)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new OutboxConfigurationProperties.Backoff(Duration.ofSeconds(2), 0.5,
                Duration.ofMinutes(5))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new OutboxConfigurationProperties.Backoff(Duration.ofMinutes(10), 2.0,
                Duration.ofMinutes(5))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new OutboxConfigurationProperties.Cleanup(Duration.ofHours(1), Duration.ofDays(-1)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
