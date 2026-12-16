package io.github.hirannor.hexadocs.infrastructure.messaging.outbox;

import io.github.hirannor.hexadocs.infrastructure.messaging.MessageId;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Stores the messages of the transactional outbox. A shared technical concern of messaging, not a domain aggregate:
 * the messaging adapter writes and relays outbox messages through this interface, and a persistence adapter
 * implements it.
 *
 * <p>Every method joins the caller's active transaction and runs in a short transaction of its own when there is
 * none. Appending inside the transaction of a business change therefore commits or rolls back the message together
 * with that change.</p>
 */
public interface OutboxRepository {

    /**
     * Stores a pending message that is due immediately. Storing the same message id again changes nothing and does
     * not fail, so the caller's transaction is not rolled back.
     *
     * @param messageId the message's identifier
     * @param type      the message's type name
     * @param payload   the serialized message
     * @param createdAt the time the message was stored
     * @return {@code true} if the message was stored, {@code false} if a message with the same id already exists
     */
    boolean append(final MessageId messageId, final String type, final String payload, final Instant createdAt);

    /**
     * Finds a stored message, published or pending, by its message id.
     *
     * @param messageId the message's identifier
     * @return the stored message, or empty if there is none
     */
    Optional<OutboxMessage> findByMessageId(final MessageId messageId);

    /**
     * Locks and returns pending messages that are due, in insertion order. Messages locked by another transaction
     * are skipped. The locks are held until the caller's transaction ends, so the caller must run in a transaction
     * that also records the outcome with {@link #markPublished} or {@link #markFailed}.
     *
     * @param now   the current time; messages whose next attempt is later are not returned
     * @param limit the maximum number of messages to return
     * @return the claimed messages, oldest first
     */
    List<OutboxMessage> claimPending(final Instant now, final int limit);

    /**
     * Marks a claimed message as published and clears its last error.
     *
     * @param id          the storage key of the message
     * @param publishedAt the time the broker confirmed the message
     */
    void markPublished(final long id, final Instant publishedAt);

    /**
     * Records a failed relay attempt. The message stays pending and becomes due again at {@code nextAttemptAt}.
     *
     * @param id            the storage key of the message
     * @param attempts      the number of failed attempts, including this one
     * @param nextAttemptAt the earliest time of the next attempt
     * @param error         the reason of the failure
     */
    void markFailed(final long id, final int attempts, final Instant nextAttemptAt, final String error);

    /**
     * Deletes published messages that were published before the cutoff. Pending messages are never deleted.
     *
     * @param cutoff the publication time before which published messages are deleted
     * @return the number of deleted messages
     */
    int deletePublishedBefore(final Instant cutoff);
}
