package io.github.hirannor.hexadocs.infrastructure.messaging;

/**
 * Publishes messages to an external messaging infrastructure.
 *
 * <p>Delivery is at-least-once, so consumers must tolerate duplicates. An implementation may store a message
 * transactionally and deliver it after commit (the RabbitMQ adapter does this for ingestion events): it then joins
 * the caller's active transaction, so the message is delivered only if that transaction commits. Without an active
 * transaction, the message is stored in a short transaction of its own before this method returns.</p>
 */
public interface MessagePublisher {

    /**
     * Publishes a message.
     *
     * @param message the message to publish
     */
    void publish(final Message message);
}