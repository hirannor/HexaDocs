package io.github.hirannor.hexadocs.adapter.messaging.eventbus.rabbit;

import io.github.hirannor.hexadocs.application.document.service.DocumentTextExtracted;
import io.github.hirannor.hexadocs.application.document.service.DocumentTextExtractionFailed;
import io.github.hirannor.hexadocs.application.document.service.DocumentVectorIndexingFailed;
import io.github.hirannor.hexadocs.application.document.usecase.DocumentVectorIndexed;
import io.github.hirannor.hexadocs.domain.document.events.DocumentRegistered;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobStarted;
import io.github.hirannor.hexadocs.infrastructure.messaging.Message;
import io.github.hirannor.hexadocs.infrastructure.messaging.MessagePublisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.AbstractJavaTypeMapper;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Set;

import static io.github.hirannor.hexadocs.adapter.messaging.eventbus.rabbit.RabbitMqMessagingConfiguration.MESSAGE_QUEUE_RK;

/**
 * Publishes messages either through the transactional outbox or directly to RabbitMQ.
 * <ul>
 *     <li>Ingestion events ({@link #OUTBOX_ROUTED}) are written to {@code HEX_OUTBOX_MESSAGES} in the caller's
 *     transaction, or in a short transaction of their own when there is none. {@link OutboxRelay} sends them after
 *     commit. A new ingestion event type must be added to {@link #OUTBOX_ROUTED}.</li>
 *     <li>Every other message (knowledge-base and chat events) is sent directly, as before the outbox.</li>
 * </ul>
 */
@Component
class RabbitMqMessagePublisher implements MessagePublisher {

    static final Set<Class<? extends Message>> OUTBOX_ROUTED = Set.of(
            DocumentRegistered.class,
            IngestionJobStarted.class,
            DocumentTextExtracted.class,
            DocumentTextExtractionFailed.class,
            DocumentVectorIndexed.class,
            DocumentVectorIndexingFailed.class
    );

    private static final Logger LOGGER = LoggerFactory.getLogger(RabbitMqMessagePublisher.class);

    private final RabbitTemplate rabbitTemplate;
    private final RabbitMqConfigurationProperties properties;
    private final JacksonJsonMessageConverter messageConverter;
    private final OutboxStore outbox;
    private final TransactionOperations transactions;

    RabbitMqMessagePublisher(final RabbitTemplate rabbitTemplate, final RabbitMqConfigurationProperties properties,
                             final JacksonJsonMessageConverter messageConverter, final OutboxStore outbox,
                             final PlatformTransactionManager transactionManager) {
        this.rabbitTemplate = rabbitTemplate;
        this.properties = properties;
        this.messageConverter = messageConverter;
        this.outbox = outbox;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    @Override
    public void publish(final Message message) {
        if (OUTBOX_ROUTED.contains(message.getClass())) {
            transactions.executeWithoutResult(status -> appendToOutbox(message));
            return;
        }

        this.rabbitTemplate.convertAndSend(properties.getExchange(), MESSAGE_QUEUE_RK, message);
    }

    private void appendToOutbox(final Message message) {
        final String messageId = message.id().asText();

        final org.springframework.amqp.core.Message converted =
                messageConverter.toMessage(message, new MessageProperties());

        final String type = converted.getMessageProperties().getHeader(AbstractJavaTypeMapper.DEFAULT_CLASSID_FIELD_NAME);
        final String payload = new String(converted.getBody(), StandardCharsets.UTF_8);

        if (outbox.append(messageId, type, payload, Instant.now())) {
            LOGGER.debug("Message stored in outbox | messageId={} | type={}", messageId, type);
            return;
        }

        final OutboxMessage existing = outbox.findByMessageId(messageId).orElseThrow(
                () -> new IllegalStateException("Outbox message conflict without a stored row | messageId=" + messageId));

        if (!existing.type().equals(type) || !existing.payload().equals(payload)) {
            throw new IllegalStateException(
                    "Outbox already holds a different message with the same id | messageId=" + messageId);
        }

        LOGGER.info("Outbox message already stored, skipped | messageId={} | type={}", messageId, type);
    }
}
