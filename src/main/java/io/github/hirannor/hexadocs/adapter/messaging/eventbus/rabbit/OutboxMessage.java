package io.github.hirannor.hexadocs.adapter.messaging.eventbus.rabbit;

/**
 * A pending row of {@code HEX_OUTBOX_MESSAGES}: one serialized message waiting to be relayed.
 *
 * @param id        the row's surrogate key, which is also the relay order
 * @param messageId the message's {@code MessageId} as text
 * @param type      the message's class name, sent as the AMQP type header
 * @param payload   the message serialized by the RabbitMQ message converter
 * @param attempts  the number of failed relay attempts so far
 */
record OutboxMessage(long id, String messageId, String type, String payload, int attempts) {
}
