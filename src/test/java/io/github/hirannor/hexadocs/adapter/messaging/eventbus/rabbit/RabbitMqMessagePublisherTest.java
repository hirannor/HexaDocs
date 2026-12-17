package io.github.hirannor.hexadocs.adapter.messaging.eventbus.rabbit;

import io.github.hirannor.hexadocs.application.chat.service.AnswerGenerated;
import io.github.hirannor.hexadocs.application.chat.usecase.Answer;
import io.github.hirannor.hexadocs.application.document.service.classification.DocumentClassificationFailed;
import io.github.hirannor.hexadocs.application.document.service.classification.DocumentClassified;
import io.github.hirannor.hexadocs.application.document.service.extraction.DocumentTextExtracted;
import io.github.hirannor.hexadocs.application.document.service.extraction.DocumentTextExtractionFailed;
import io.github.hirannor.hexadocs.application.document.service.indexing.DocumentVectorIndexingFailed;
import io.github.hirannor.hexadocs.application.document.service.processing.DocumentProcessingFailed;
import io.github.hirannor.hexadocs.application.document.usecase.DocumentVectorIndexed;
import io.github.hirannor.hexadocs.domain.conversation.ConversationId;
import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.document.events.DocumentRegistered;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobStarted;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseCreated;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;
import io.github.hirannor.hexadocs.infrastructure.messaging.Message;
import io.github.hirannor.hexadocs.infrastructure.messaging.outbox.OutboxMessage;
import io.github.hirannor.hexadocs.infrastructure.messaging.outbox.OutboxRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;

import java.nio.charset.StandardCharsets;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class RabbitMqMessagePublisherTest {

    private static final String EXCHANGE = "messages.exchange";

    private final DocumentId documentId = DocumentId.generate();
    private final KnowledgeBaseId knowledgeBaseId = KnowledgeBaseId.generate();

    private RabbitTemplate rabbitTemplate;
    private OutboxRepository outbox;
    private JacksonJsonMessageConverter converter;
    private RabbitMqMessagePublisher publisher;

    @BeforeEach
    void setUp() {
        rabbitTemplate = mock(RabbitTemplate.class);
        outbox = mock(OutboxRepository.class);

        final RabbitMqConfigurationProperties properties = new RabbitMqConfigurationProperties();
        properties.setExchange(EXCHANGE);

        converter = new RabbitMqMessagingConfiguration(properties).messageConverter();
        publisher = new RabbitMqMessagePublisher(rabbitTemplate, properties, converter, outbox);
    }

    @Test
    void allIngestionEventsAreRoutedThroughTheOutbox() {
        assertThat(RabbitMqMessagePublisher.OUTBOX_ROUTED).containsExactlyInAnyOrder(
                DocumentRegistered.class,
                IngestionJobStarted.class,
                DocumentTextExtracted.class,
                DocumentTextExtractionFailed.class,
                DocumentClassified.class,
                DocumentClassificationFailed.class,
                DocumentProcessingFailed.class,
                io.github.hirannor.hexadocs.application.document.service.processing.ReceiptProcessingRequested.class,
                io.github.hirannor.hexadocs.application.receipt.service.ReceiptExtracted.class,
                io.github.hirannor.hexadocs.application.receipt.service.ReceiptExtractionFailed.class,
                DocumentVectorIndexed.class,
                DocumentVectorIndexingFailed.class);
    }

    @Test
    void ingestionEventIsAppendedToOutboxWithItsIdTypeAndConverterPayload() {
        final DocumentRegistered event = DocumentRegistered.record(documentId, knowledgeBaseId, "doc.pdf");
        when(outbox.append(any(), anyString(), anyString(), any())).thenReturn(true);

        publisher.publish(event);

        final ArgumentCaptor<String> payload = ArgumentCaptor.forClass(String.class);
        verify(outbox).append(eq(event.id()), eq(DocumentRegistered.class.getName()), payload.capture(), any());
        assertThat(payload.getValue()).isEqualTo(serialize(event));
        verifyNoInteractions(rabbitTemplate);
    }

    @Test
    void knowledgeBaseAndChatEventsAreSentDirectly() {
        final KnowledgeBaseCreated created = KnowledgeBaseCreated.record(knowledgeBaseId, "kb");
        final AnswerGenerated answer = AnswerGenerated.record(Answer.of("42", ConversationId.generate()));

        publisher.publish(created);
        publisher.publish(answer);

        verify(rabbitTemplate).convertAndSend(EXCHANGE, RabbitMqMessagingConfiguration.MESSAGE_QUEUE_RK, created);
        verify(rabbitTemplate).convertAndSend(EXCHANGE, RabbitMqMessagingConfiguration.MESSAGE_QUEUE_RK, answer);
        verifyNoInteractions(outbox);
    }

    @Test
    void repeatedIdenticalMessageIsSkippedWithoutFailing() {
        final DocumentRegistered event = DocumentRegistered.record(documentId, knowledgeBaseId, "doc.pdf");
        givenAlreadyStored(event, DocumentRegistered.class.getName(), serialize(event));

        assertThatCode(() -> publisher.publish(event)).doesNotThrowAnyException();

        verifyNoInteractions(rabbitTemplate);
    }

    @Test
    void repeatedMessageIdWithDifferentContentFails() {
        final DocumentRegistered event = DocumentRegistered.record(documentId, knowledgeBaseId, "doc.pdf");
        givenAlreadyStored(event, DocumentRegistered.class.getName(), "{\"other\":true}");

        assertThatThrownBy(() -> publisher.publish(event))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(event.id().asText());
    }

    private void givenAlreadyStored(final Message event, final String type, final String payload) {
        when(outbox.append(any(), anyString(), anyString(), any())).thenReturn(false);
        when(outbox.findByMessageId(event.id()))
                .thenReturn(Optional.of(new OutboxMessage(1L, event.id(), type, payload, 0)));
    }

    private String serialize(final Message message) {
        return new String(converter.toMessage(message, new MessageProperties()).getBody(), StandardCharsets.UTF_8);
    }
}
