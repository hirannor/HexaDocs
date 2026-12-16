package io.github.hirannor.hexadocs.adapter.messaging.eventbus.rabbit;

import io.github.hirannor.hexadocs.infrastructure.messaging.outbox.OutboxRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class OutboxCleanupTest {

    @Test
    void deletesPublishedRowsOlderThanTheRetention() {
        final Duration retention = Duration.ofDays(7);
        final OutboxRepository outbox = mock(OutboxRepository.class);
        final OutboxCleanup cleanup = new OutboxCleanup(outbox, new OutboxConfigurationProperties(
                new OutboxConfigurationProperties.Relay(Duration.ofSeconds(1), 50, Duration.ofSeconds(5)),
                new OutboxConfigurationProperties.Backoff(Duration.ofSeconds(2), 2.0, Duration.ofMinutes(5)),
                new OutboxConfigurationProperties.Cleanup(Duration.ofHours(1), retention)));

        final Instant before = Instant.now();
        cleanup.deletePublished();
        final Instant after = Instant.now();

        final ArgumentCaptor<Instant> cutoff = ArgumentCaptor.forClass(Instant.class);
        verify(outbox).deletePublishedBefore(cutoff.capture());
        assertThat(cutoff.getValue()).isBetween(before.minus(retention), after.minus(retention));
    }
}
