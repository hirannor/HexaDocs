package io.github.hirannor.hexadocs.adapter.messaging.eventbus.rabbit;

import io.github.hirannor.hexadocs.application.document.usecase.DocumentVectorIndexed;
import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobId;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;
import io.github.hirannor.hexadocs.infrastructure.messaging.Message;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.listener.MessageListenerContainer;
import org.springframework.amqp.rabbit.listener.MethodRabbitListenerEndpoint;
import org.springframework.amqp.rabbit.listener.SimpleMessageListenerContainer;
import org.springframework.amqp.rabbit.listener.adapter.MessagingMessageListenerAdapter;
import org.springframework.amqp.support.converter.DefaultJacksonJavaTypeMapper;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.messaging.handler.annotation.support.DefaultMessageHandlerMethodFactory;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

/**
 * Drives the real listener adapter and message converter, so the classifier is tested against the exceptions a
 * listener invocation actually throws.
 */
class PoisonMessageClassifierTest {

    private final PoisonMessageClassifier classifier = new PoisonMessageClassifier();

    private JacksonJsonMessageConverter converter;
    private MessagingMessageListenerAdapter listener;
    private RuntimeException handlerFailure;

    @BeforeEach
    void setUp() throws NoSuchMethodException {
        converter = new RabbitMqMessagingConfiguration(new RabbitMqConfigurationProperties()).messageConverter();
        handlerFailure = null;

        final ExposedEndpoint endpoint = new ExposedEndpoint();
        endpoint.setBean(this);
        endpoint.setMethod(PoisonMessageClassifierTest.class.getDeclaredMethod("onMessage", Message.class));
        endpoint.setMessageConverter(converter);

        final DefaultMessageHandlerMethodFactory handlerMethods = new DefaultMessageHandlerMethodFactory();
        handlerMethods.afterPropertiesSet();
        endpoint.setMessageHandlerMethodFactory(handlerMethods);

        listener = endpoint.listener(new SimpleMessageListenerContainer());
    }

    @Test
    void unparsableBodyIsPoison() {
        final Throwable failure = invoke(amqpMessage("not json", DocumentVectorIndexed.class.getName()));

        assertThat(failure).isNotNull();
        assertThat(classifier.test(failure)).isTrue();
    }

    @Test
    void untrustedTypeIsPoison() {
        final Throwable failure = invoke(amqpMessage("{}", "org.example.NotTrusted"));

        assertThat(failure).rootCause().hasMessageContaining("is not in the trusted packages");

        assertThat(failure).isNotNull();
        assertThat(classifier.test(failure)).isTrue();
    }

    @Test
    void missingTypeHeaderIsPoison() {
        final Throwable failure = invoke(amqpMessage("{}", null));

        assertThat(failure).isNotNull();
        assertThat(classifier.test(failure)).isTrue();
    }

    @Test
    void handlerFailureIsRetried() {
        handlerFailure = new IllegalStateException("Job not found");

        final Throwable failure = invoke(converter.toMessage(
                DocumentVectorIndexed.record(IngestionJobId.generate(), DocumentId.generate(),
                        KnowledgeBaseId.generate(), 3), new MessageProperties()));

        assertThat(failure).hasRootCauseInstanceOf(IllegalStateException.class);
        assertThat(classifier.test(failure)).isFalse();
    }

    @Test
    void validMessageIsDelivered() {
        final Throwable failure = invoke(converter.toMessage(
                DocumentVectorIndexed.record(IngestionJobId.generate(), DocumentId.generate(),
                        KnowledgeBaseId.generate(), 3), new MessageProperties()));

        assertThat(failure).isNull();
    }

    void onMessage(final Message message) {
        if (handlerFailure != null) {
            throw handlerFailure;
        }
    }

    private Throwable invoke(final org.springframework.amqp.core.Message message) {
        return catchThrowable(() -> listener.onMessage(message, null));
    }

    private static org.springframework.amqp.core.Message amqpMessage(final String body, final String type) {
        final MessageProperties properties = new MessageProperties();
        properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        properties.setMessageId("message-1");

        if (type != null) {
            properties.setHeader(DefaultJacksonJavaTypeMapper.DEFAULT_CLASSID_FIELD_NAME, type);
        }

        return new org.springframework.amqp.core.Message(body.getBytes(StandardCharsets.UTF_8), properties);
    }

    private static final class ExposedEndpoint extends MethodRabbitListenerEndpoint {
        MessagingMessageListenerAdapter listener(final MessageListenerContainer container) {
            return createMessageListener(container);
        }
    }
}
