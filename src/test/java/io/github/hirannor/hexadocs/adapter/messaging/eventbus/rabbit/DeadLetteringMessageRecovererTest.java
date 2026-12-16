package io.github.hirannor.hexadocs.adapter.messaging.eventbus.rabbit;

import io.github.hirannor.hexadocs.application.document.usecase.DocumentVectorIndexed;
import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobId;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobStarted;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DeadLetteringMessageRecovererTest {

    private final DeadLetteringMessageRecoverer recoverer = new DeadLetteringMessageRecoverer();
    private final JacksonJsonMessageConverter converter =
            new RabbitMqMessagingConfiguration(new RabbitMqConfigurationProperties()).messageConverter();

    @Test
    void rejectsWithoutRequeueSoTheBrokerDeadLettersTheMessage() {
        final Message message = raw("{}");

        assertThatThrownBy(() -> recoverer.recover(message, new IllegalStateException("Job not found")))
                .hasCauseInstanceOf(AmqpRejectAndDontRequeueException.class);
    }

    @Test
    void readsTheIngestionJobIdOfStageEvents() {
        final IngestionJobId jobId = IngestionJobId.generate();

        final Message message = converter.toMessage(
                DocumentVectorIndexed.record(jobId, DocumentId.generate(), KnowledgeBaseId.generate(), 4),
                new MessageProperties());

        assertThat(recoverer.ingestionJobIdOf(message)).contains(jobId.asText());
    }

    @Test
    void readsTheJobIdOfIngestionJobStarted() {
        final IngestionJobId jobId = IngestionJobId.generate();

        final Message message = converter.toMessage(
                IngestionJobStarted.record(jobId, DocumentId.generate(), KnowledgeBaseId.generate()),
                new MessageProperties());

        assertThat(recoverer.ingestionJobIdOf(message)).contains(jobId.asText());
    }

    @Test
    void hasNoIngestionJobIdForUnreadableOrUnrelatedBodies() {
        assertThat(recoverer.ingestionJobIdOf(raw("not json"))).isEmpty();
        assertThat(recoverer.ingestionJobIdOf(raw("[1, 2]"))).isEmpty();
        assertThat(recoverer.ingestionJobIdOf(raw("{\"name\": \"kb\"}"))).isEmpty();
        assertThat(recoverer.ingestionJobIdOf(raw(""))).isEmpty();
    }

    private static Message raw(final String body) {
        return new Message(body.getBytes(StandardCharsets.UTF_8), new MessageProperties());
    }
}
