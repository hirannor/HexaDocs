package io.github.hirannor.hexadocs.infrastructure.messaging.outbox;

import io.github.hirannor.hexadocs.infrastructure.messaging.MessageId;

/**
 * A stored outbox message waiting to be relayed: one serialized message of the transactional outbox.
 *
 * @param id        the storage key, which is also the relay order (insertion order)
 * @param messageId the message's identifier, preserved on the AMQP message and in the consumer
 * @param type      the message's type name, as written by the message converter
 * @param payload   the serialized message
 * @param attempts  the number of failed relay attempts so far
 */
public record OutboxMessage(long id, MessageId messageId, String type, String payload, int attempts) {
}
