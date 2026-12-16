package io.github.hirannor.hexadocs.adapter.messaging.eventbus.rabbit;

import io.github.hirannor.hexadocs.infrastructure.messaging.outbox.OutboxRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;

/**
 * Deletes published outbox rows once they are older than the retention. Pending rows are never deleted.
 */
@Component
class OutboxCleanup {

    private static final Logger LOGGER = LoggerFactory.getLogger(OutboxCleanup.class);

    private final OutboxRepository outbox;
    private final Duration retention;

    OutboxCleanup(final OutboxRepository outbox, final OutboxConfigurationProperties properties) {
        this.outbox = outbox;
        this.retention = properties.cleanup().retention();
    }

    @Scheduled(fixedDelayString = "${messaging.outbox.cleanup.interval}")
    void deletePublished() {
        final Instant cutoff = Instant.now().minus(retention);

        final int deleted = outbox.deletePublishedBefore(cutoff);

        if (deleted > 0) {
            LOGGER.info("Published outbox messages removed | count={} | publishedBefore={}", deleted, cutoff);
        }
    }
}
