package io.github.hirannor.hexadocs.adapter.persistence.jpa.outbox;

import io.github.hirannor.hexadocs.adapter.persistence.jpa.outbox.mapping.OutboxMessageEntityToOutboxMessageMapper;
import io.github.hirannor.hexadocs.infrastructure.messaging.MessageId;
import io.github.hirannor.hexadocs.infrastructure.messaging.outbox.OutboxMessage;
import io.github.hirannor.hexadocs.infrastructure.messaging.outbox.OutboxRepository;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

/**
 * JPA implementation of the outbox. {@code REQUIRED} propagation: every method joins the caller's transaction, so an
 * appended message commits with the business change, and claimed rows stay locked until the relay's transaction
 * ends. Publication and failure are recorded on the managed entities and written by dirty checking at commit.
 */
@Repository
@Transactional
class JpaOutboxRepository implements OutboxRepository {

    private static final int MAX_ERROR_LENGTH = 1000;

    private final OutboxMessageSpringDataJpaRepository outboxMessages;
    private final Function<OutboxMessageEntity, OutboxMessage> mapToOutboxMessage;

    JpaOutboxRepository(final OutboxMessageSpringDataJpaRepository outboxMessages) {
        this.outboxMessages = outboxMessages;
        this.mapToOutboxMessage = new OutboxMessageEntityToOutboxMessageMapper();
    }

    @Override
    public boolean append(final MessageId messageId, final String type, final String payload,
                          final Instant createdAt) {
        return outboxMessages.insertIfAbsent(messageId.asText(), type, payload, createdAt) == 1;
    }

    @Override
    public Optional<OutboxMessage> findByMessageId(final MessageId messageId) {
        return outboxMessages.findByMessageId(messageId.asText()).map(mapToOutboxMessage);
    }

    @Override
    public List<OutboxMessage> claimPending(final Instant now, final int limit) {
        return outboxMessages.findDuePendingForUpdate(now, limit).stream().map(mapToOutboxMessage).toList();
    }

    @Override
    public void markPublished(final long id, final Instant publishedAt) {
        final OutboxMessageEntity entity = load(id);

        entity.setPublishedAt(publishedAt);
        entity.setLastError(null);
    }

    @Override
    public void markFailed(final long id, final int attempts, final Instant nextAttemptAt, final String error) {
        final OutboxMessageEntity entity = load(id);

        entity.setAttempts(attempts);
        entity.setNextAttemptAt(nextAttemptAt);
        entity.setLastError(truncate(error));
    }

    @Override
    public int deletePublishedBefore(final Instant cutoff) {
        return outboxMessages.deletePublishedBefore(cutoff);
    }

    /**
     * Returns the managed entity. Within the relay's transaction it is the instance already loaded by
     * {@link #claimPending}, so no additional query is issued.
     */
    private OutboxMessageEntity load(final long id) {
        return outboxMessages.findById(id)
                .orElseThrow(() -> new IllegalStateException("Outbox message not found: " + id));
    }

    private static String truncate(final String error) {
        if (error == null || error.length() <= MAX_ERROR_LENGTH) {
            return error;
        }

        return error.substring(0, MAX_ERROR_LENGTH);
    }
}
