package io.github.hirannor.hexadocs.adapter.messaging.eventbus.rabbit;

import io.github.hirannor.hexadocs.infrastructure.messaging.outbox.OutboxMessage;
import io.github.hirannor.hexadocs.infrastructure.messaging.outbox.OutboxRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.core.ReturnedMessage;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.DefaultJacksonJavaTypeMapper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static io.github.hirannor.hexadocs.adapter.messaging.eventbus.rabbit.RabbitMqMessagingConfiguration.MESSAGE_QUEUE_RK;

/**
 * Relays pending outbox messages from the {@link OutboxRepository} to RabbitMQ with publisher confirms.
 * <ul>
 *     <li>Each tick claims one batch of due messages in insertion order, in one transaction. The claimed rows stay
 *     locked (other relays skip them) and the connection is held until the whole batch is sent and its outcome
 *     recorded, so a tick can last up to about batch size × confirm timeout when the broker acknowledges
 *     slowly.</li>
 *     <li>Rows are sent one at a time. A row is marked published only after a positive broker ack without a return.
 *     A nack, confirm timeout, unroutable return or send failure keeps it pending, records the attempt and error,
 *     schedules the next attempt with exponential backoff, and ends the batch. Rows are never dropped.</li>
 *     <li>Delivery is at-least-once: if the transaction cannot commit after a successful send, the row is sent
 *     again later. The ingestion consumers are idempotent.</li>
 * </ul>
 */
@Component
class OutboxRelay {

    private static final Logger LOGGER = LoggerFactory.getLogger(OutboxRelay.class);

    private final OutboxRepository outbox;
    private final RabbitTemplate rabbitTemplate;
    private final RabbitMqConfigurationProperties rabbitProperties;
    private final OutboxConfigurationProperties.Relay relaySettings;
    private final OutboxConfigurationProperties.Backoff backoff;
    private final TransactionOperations transactions;

    OutboxRelay(final OutboxRepository outbox, final RabbitTemplate rabbitTemplate,
                final RabbitMqConfigurationProperties rabbitProperties,
                final OutboxConfigurationProperties outboxProperties,
                final PlatformTransactionManager transactionManager) {
        this.outbox = outbox;
        this.rabbitTemplate = rabbitTemplate;
        this.rabbitProperties = rabbitProperties;
        this.relaySettings = outboxProperties.relay();
        this.backoff = outboxProperties.backoff();
        this.transactions = new TransactionTemplate(transactionManager);
    }

    @Scheduled(fixedDelayString = "${messaging.outbox.relay.poll-interval}")
    void relay() {
        transactions.executeWithoutResult(status -> relayBatch());
    }

    private void relayBatch() {
        final List<OutboxMessage> pending = outbox.claimPending(Instant.now(), relaySettings.batchSize());

        for (final OutboxMessage message : pending) {
            final Optional<String> failure = send(message);

            if (failure.isPresent()) {
                recordFailure(message, failure.get());
                return;
            }

            outbox.markPublished(message.id(), Instant.now());

            LOGGER.debug("Outbox message relayed | messageId={} | type={}", message.messageId().asText(),
                    message.type());
        }
    }

    /**
     * Sends one row and waits for its publisher confirm.
     *
     * @return the failure reason, or empty after a positive ack without a return
     */
    private Optional<String> send(final OutboxMessage message) {
        final CorrelationData correlation = new CorrelationData(message.messageId().asText());
        final Duration timeout = relaySettings.confirmTimeout();

        try {
            rabbitTemplate.send(rabbitProperties.getExchange(), MESSAGE_QUEUE_RK, toAmqpMessage(message),
                    correlation);

            final CorrelationData.Confirm confirm =
                    correlation.getFuture().get(timeout.toMillis(), TimeUnit.MILLISECONDS);

            if (!confirm.ack()) {
                return Optional.of(confirm.reason() != null ? "Broker nack: " + confirm.reason() : "Broker nack");
            }

            final ReturnedMessage returned = correlation.getReturned();

            if (returned != null) {
                return Optional.of("Unroutable message returned: " + returned.getReplyCode() + " "
                        + returned.getReplyText());
            }

            return Optional.empty();
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.of("Interrupted while waiting for the publisher confirm");
        } catch (final TimeoutException e) {
            return Optional.of("Publisher confirm timed out after " + timeout);
        } catch (final ExecutionException e) {
            return Optional.of("Publisher confirm failed: " + describe(e.getCause()));
        } catch (final AmqpException e) {
            return Optional.of("Send failed: " + describe(e));
        }
    }

    private void recordFailure(final OutboxMessage message, final String error) {
        final int attempts = message.attempts() + 1;
        final Instant nextAttemptAt = Instant.now().plus(backoff.delayAfter(attempts));

        outbox.markFailed(message.id(), attempts, nextAttemptAt, error);

        LOGGER.warn("Outbox message relay failed | messageId={} | type={} | attempts={} | nextAttemptAt={} | error={}",
                message.messageId().asText(), message.type(), attempts, nextAttemptAt, error);
    }

    private static Message toAmqpMessage(final OutboxMessage message) {
        final MessageProperties properties = new MessageProperties();

        properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        properties.setContentEncoding(StandardCharsets.UTF_8.name());
        properties.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
        properties.setMessageId(message.messageId().asText());
        properties.setHeader(DefaultJacksonJavaTypeMapper.DEFAULT_CLASSID_FIELD_NAME, message.type());

        return new Message(message.payload().getBytes(StandardCharsets.UTF_8), properties);
    }

    private static String describe(final Throwable error) {
        if (error == null) {
            return "unknown";
        }

        return error.getMessage() != null ? error.getMessage() : error.getClass().getName();
    }
}
