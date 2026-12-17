package io.github.hirannor.hexadocs.adapter.messaging.eventbus.rabbit;

import io.github.hirannor.hexadocs.application.document.service.classification.DocumentClassificationFailed;
import io.github.hirannor.hexadocs.application.document.service.classification.DocumentClassified;
import io.github.hirannor.hexadocs.application.document.service.extraction.DocumentTextExtracted;
import io.github.hirannor.hexadocs.application.document.service.extraction.DocumentTextExtractionFailed;
import io.github.hirannor.hexadocs.application.document.service.indexing.DocumentVectorIndexingFailed;
import io.github.hirannor.hexadocs.application.document.service.processing.DocumentProcessingFailed;
import io.github.hirannor.hexadocs.application.document.service.processing.ReceiptProcessingRequested;
import io.github.hirannor.hexadocs.application.document.usecase.DocumentVectorIndexed;
import io.github.hirannor.hexadocs.application.receipt.service.ReceiptExtracted;
import io.github.hirannor.hexadocs.application.receipt.service.ReceiptExtractionFailed;
import io.github.hirannor.hexadocs.domain.document.events.DocumentRegistered;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobStarted;
import io.github.hirannor.hexadocs.infrastructure.messaging.Message;
import io.github.hirannor.hexadocs.infrastructure.messaging.MessageId;
import io.github.hirannor.hexadocs.infrastructure.messaging.MessagePublisher;
import io.github.hirannor.hexadocs.infrastructure.messaging.outbox.OutboxMessage;
import io.github.hirannor.hexadocs.infrastructure.messaging.outbox.OutboxRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.DefaultJacksonJavaTypeMapper;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Set;

import static io.github.hirannor.hexadocs.adapter.messaging.eventbus.rabbit.RabbitMqMessagingConfiguration.MESSAGE_QUEUE_RK;

/**
 * Publishes messages either through the transactional outbox or directly to RabbitMQ.
 * <ul>
 *     <li>Ingestion events ({@link #OUTBOX_ROUTED}) are appended to the {@link OutboxRepository}, which joins the
 *     caller's transaction, or runs in a short transaction of its own when there is none. {@link OutboxRelay} sends
 *     them after commit. A new ingestion event type must be added to {@link #OUTBOX_ROUTED}.</li>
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
            DocumentClassified.class,
            DocumentClassificationFailed.class,
            DocumentProcessingFailed.class,
            ReceiptProcessingRequested.class,
            ReceiptExtracted.class,
            ReceiptExtractionFailed.class,
            DocumentVectorIndexed.class,
            DocumentVectorIndexingFailed.class
    );

    private static final Logger LOGGER = LoggerFactory.getLogger(RabbitMqMessagePublisher.class);

    private final RabbitTemplate rabbitTemplate;
    private final RabbitMqConfigurationProperties properties;
    private final JacksonJsonMessageConverter messageConverter;
    private final OutboxRepository outbox;

    RabbitMqMessagePublisher(final RabbitTemplate rabbitTemplate, final RabbitMqConfigurationProperties properties,
                             final JacksonJsonMessageConverter messageConverter, final OutboxRepository outbox) {
        this.rabbitTemplate = rabbitTemplate;
        this.properties = properties;
        this.messageConverter = messageConverter;
        this.outbox = outbox;
    }

    @Override
    public void publish(final Message message) {
        if (OUTBOX_ROUTED.contains(message.getClass())) {
            appendToOutbox(message);
            return;
        }

        this.rabbitTemplate.convertAndSend(properties.getExchange(), MESSAGE_QUEUE_RK, message);
    }

    /**
     * Appends the message serialized by the RabbitMQ message converter, so the relay sends exactly what a direct
     * publish would. A repeated message id with identical content is skipped without failing the caller's
     * transaction; different content under the same id is a bug and fails fast.
     */
    private void appendToOutbox(final Message message) {
        final MessageId messageId = message.id();

        final org.springframework.amqp.core.Message converted =
                messageConverter.toMessage(message, new MessageProperties());

        final String type = converted.getMessageProperties()
                .getHeader(DefaultJacksonJavaTypeMapper.DEFAULT_CLASSID_FIELD_NAME);
        final String payload = new String(converted.getBody(), StandardCharsets.UTF_8);

        if (outbox.append(messageId, type, payload, Instant.now())) {
            LOGGER.debug("Message stored in outbox | messageId={} | type={}", messageId.asText(), type);
            return;
        }

        final OutboxMessage existing = outbox.findByMessageId(messageId).orElseThrow(() -> new IllegalStateException(
                "Outbox message conflict without a stored row | messageId=" + messageId.asText()));

        if (!existing.type().equals(type) || !existing.payload().equals(payload)) {
            throw new IllegalStateException(
                    "Outbox already holds a different message with the same id | messageId=" + messageId.asText());
        }

        LOGGER.info("Outbox message already stored, skipped | messageId={} | type={}", messageId.asText(), type);
    }
}
