
package io.github.hirannor.hexadocs.adapter.messaging.eventbus.rabbit;

import io.github.hirannor.hexadocs.application.chat.service.AnswerGenerated;
import io.github.hirannor.hexadocs.application.document.service.classification.DocumentClassificationFailed;
import io.github.hirannor.hexadocs.application.document.service.classification.DocumentClassified;
import io.github.hirannor.hexadocs.application.document.service.extraction.DocumentTextExtracted;
import io.github.hirannor.hexadocs.application.document.service.extraction.DocumentTextExtractionFailed;
import io.github.hirannor.hexadocs.application.document.service.indexing.DocumentVectorIndexingFailed;
import io.github.hirannor.hexadocs.application.document.service.processing.DocumentProcessingFailed;
import io.github.hirannor.hexadocs.application.document.usecase.DocumentVectorIndexed;
import io.github.hirannor.hexadocs.application.receipt.service.ReceiptExtracted;
import io.github.hirannor.hexadocs.domain.document.events.DocumentRegistered;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobStarted;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseCreated;
import org.aopalliance.intercept.MethodInterceptor;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.config.RetryInterceptorBuilder;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.retry.MessageRecoverer;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.rabbitmq.autoconfigure.SimpleRabbitListenerContainerFactoryConfigurer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;

@Configuration(proxyBeanMethods = false)
@ComponentScan
@ConditionalOnProperty(
        value = "adapter.messaging",
        havingValue = "rabbitmq"
)
@EnableScheduling
@EnableConfigurationProperties({RabbitMqConfigurationProperties.class, OutboxConfigurationProperties.class})
public class RabbitMqMessagingConfiguration {

    public static final String MESSAGE_QUEUE_RK = "messages";

    private static final Duration LISTENER_BACKOFF_INITIAL = Duration.ofSeconds(2);
    private static final double LISTENER_BACKOFF_MULTIPLIER = 2.0;
    private static final Duration LISTENER_BACKOFF_MAX = Duration.ofSeconds(10);

    private final RabbitMqConfigurationProperties properties;

    RabbitMqMessagingConfiguration(
            final RabbitMqConfigurationProperties properties) {
        this.properties = properties;
    }

    @Bean
    TopicExchange messageExchange() {
        return new TopicExchange(properties.getExchange());
    }

    /**
     * The message queue dead-letters rejected messages to the dead-letter exchange with their original routing key.
     * RabbitMQ cannot change the arguments of an existing queue: a queue declared before dead-lettering existed must
     * be deleted once (see docs/EVENT-DELIVERY.md, queue migration), otherwise the listener refuses to start.
     */
    @Bean
    Queue messageQueue() {
        return QueueBuilder.durable(properties.getQueueName())
                .deadLetterExchange(properties.getDeadLetter().getExchange())
                .build();
    }

    @Bean
    DirectExchange deadLetterExchange() {
        return new DirectExchange(properties.getDeadLetter().getExchange());
    }

    @Bean
    Queue deadLetterQueue() {
        return QueueBuilder.durable(properties.getDeadLetter().getQueueName())
                .build();
    }

    @Bean
    Binding deadLetterQueueBinding(
            final Queue deadLetterQueue,
            final DirectExchange deadLetterExchange) {

        return BindingBuilder.bind(deadLetterQueue)
                .to(deadLetterExchange)
                .with(MESSAGE_QUEUE_RK);
    }

    @Bean
    Binding createHexaQueueBinding(
            final Queue messageQueue,
            final TopicExchange messageExchange) {

        return BindingBuilder.bind(messageQueue)
                .to(messageExchange)
                .with(MESSAGE_QUEUE_RK);
    }

    @Bean
    JacksonJsonMessageConverter messageConverter() {
        return new StrictJacksonJsonMessageConverter(
                KnowledgeBaseCreated.class.getPackageName(),
                DocumentRegistered.class.getPackageName(),
                IngestionJobStarted.class.getPackageName(),
                AnswerGenerated.class.getPackageName(),
                DocumentTextExtracted.class.getPackageName(),
                DocumentTextExtractionFailed.class.getPackageName(),
                DocumentClassified.class.getPackageName(),
                DocumentClassificationFailed.class.getPackageName(),
                DocumentProcessingFailed.class.getPackageName(),
                DocumentVectorIndexed.class.getPackageName(),
                DocumentVectorIndexingFailed.class.getPackageName(),
                ReceiptExtracted.class.getPackageName()
        );
    }

    @Bean(name = "rabbitListenerContainerFactory")
    SimpleRabbitListenerContainerFactory rabbitListenerContainerFactory(
            final SimpleRabbitListenerContainerFactoryConfigurer configurer,
            final ConnectionFactory connectionFactory,
            final JacksonJsonMessageConverter messageConverter) {

        final SimpleRabbitListenerContainerFactory factory =
                new SimpleRabbitListenerContainerFactory();

        configurer.configure(factory, connectionFactory);

        factory.setMessageConverter(messageConverter);

        // Fail at startup instead of consuming from a queue declared without the dead-letter arguments.
        factory.setMismatchedQueuesFatal(true);

        factory.setAdviceChain(retryAdvice(properties.getRetry().getMaxAttempts(), LISTENER_BACKOFF_INITIAL,
                new DeadLetteringMessageRecoverer()));

        return factory;
    }

    /**
     * Builds the listener's retry advice. A processing failure is retried up to {@code maxAttempts} attempts in all,
     * with exponential backoff; a poison message is not retried. Either way the recoverer finally rejects the message
     * without requeueing, and the broker dead-letters it.
     */
    static MethodInterceptor retryAdvice(final int maxAttempts, final Duration initialBackoff,
                                         final MessageRecoverer recoverer) {
        final PoisonMessageClassifier poisonMessages = new PoisonMessageClassifier();

        return RetryInterceptorBuilder.stateless()
                .maxRetries(maxAttempts - 1)
                .backOffOptions(initialBackoff.toMillis(), LISTENER_BACKOFF_MULTIPLIER,
                        LISTENER_BACKOFF_MAX.toMillis())
                .configureRetryPolicy(retryPolicy -> retryPolicy.predicate(poisonMessages.negate()))
                .recoverer(recoverer)
                .build();
    }
}
