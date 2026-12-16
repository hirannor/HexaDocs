package io.github.hirannor.hexadocs.adapter.persistence.jpa.outbox;

import io.github.hirannor.hexadocs.infrastructure.messaging.MessageId;
import io.github.hirannor.hexadocs.infrastructure.messaging.outbox.OutboxMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class JpaOutboxRepositoryTest {

    private final MessageId messageId = MessageId.generate();
    private final Instant now = Instant.parse("2026-12-16T12:00:00Z");

    private OutboxMessageSpringDataJpaRepository outboxMessages;
    private JpaOutboxRepository repository;

    @BeforeEach
    void setUp() {
        outboxMessages = mock(OutboxMessageSpringDataJpaRepository.class);
        repository = new JpaOutboxRepository(outboxMessages);
    }

    @Test
    void appendReportsWhetherTheRowWasInserted() {
        when(outboxMessages.insertIfAbsent(messageId.asText(), "type", "{}", now)).thenReturn(1, 0);

        assertThat(repository.append(messageId, "type", "{}", now)).isTrue();
        assertThat(repository.append(messageId, "type", "{}", now)).isFalse();
    }

    @Test
    void claimPendingMapsLockedRowsInOrder() {
        final OutboxMessageEntity first = entity(1L, messageId, 0);
        final OutboxMessageEntity second = entity(6L, MessageId.generate(), 2);
        when(outboxMessages.findDuePendingForUpdate(now, 10)).thenReturn(List.of(first, second));

        final List<OutboxMessage> claimed = repository.claimPending(now, 10);

        assertThat(claimed).extracting(OutboxMessage::id).containsExactly(1L, 6L);
        assertThat(claimed.getFirst()).isEqualTo(new OutboxMessage(1L, messageId, "type", "{}", 0));
        assertThat(claimed.get(1).attempts()).isEqualTo(2);
    }

    @Test
    void markPublishedUpdatesTheManagedEntity() {
        final OutboxMessageEntity entity = entity(1L, messageId, 1);
        entity.setLastError("Broker nack");
        when(outboxMessages.findById(1L)).thenReturn(Optional.of(entity));

        repository.markPublished(1L, now);

        assertThat(entity.getPublishedAt()).isEqualTo(now);
        assertThat(entity.getLastError()).isNull();
    }

    @Test
    void markFailedRecordsAttemptBackoffAndTruncatedError() {
        final OutboxMessageEntity entity = entity(1L, messageId, 0);
        when(outboxMessages.findById(1L)).thenReturn(Optional.of(entity));

        repository.markFailed(1L, 1, now.plusSeconds(2), "x".repeat(1500));

        assertThat(entity.getAttempts()).isEqualTo(1);
        assertThat(entity.getNextAttemptAt()).isEqualTo(now.plusSeconds(2));
        assertThat(entity.getLastError()).hasSize(1000);
        assertThat(entity.getPublishedAt()).isNull();
    }

    @Test
    void markingAMissingRowFails() {
        when(outboxMessages.findById(1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> repository.markPublished(1L, now)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void deletePublishedBeforeDelegatesTheCutoff() {
        when(outboxMessages.deletePublishedBefore(now)).thenReturn(3);

        assertThat(repository.deletePublishedBefore(now)).isEqualTo(3);
        verify(outboxMessages).deletePublishedBefore(now);
    }

    private static OutboxMessageEntity entity(final long id, final MessageId messageId, final int attempts) {
        final OutboxMessageEntity entity = new OutboxMessageEntity();

        entity.setId(id);
        entity.setMessageId(messageId.asText());
        entity.setMessageType("type");
        entity.setPayload("{}");
        entity.setAttempts(attempts);

        return entity;
    }
}
