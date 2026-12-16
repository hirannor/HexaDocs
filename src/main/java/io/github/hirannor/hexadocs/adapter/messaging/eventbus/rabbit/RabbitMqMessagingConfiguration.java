
package io.github.hirannor.hexadocs.adapter.messaging.eventbus.rabbit;

import io.github.hirannor.hexadocs.application.chat.service.AnswerGenerated;
import io.github.hirannor.hexadocs.application.document.service.DocumentTextExtracted;
import io.github.hirannor.hexadocs.application.document.service.DocumentTextExtractionFailed;
import io.github.hirannor.hexadocs.application.document.service.DocumentVectorIndexingFailed;
import io.github.hirannor.hexadocs.application.document.usecase.DocumentVectorIndexed;
import io.github.hirannor.hexadocs.domain.document.events.DocumentRegistered;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobStarted;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseCreated;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.config.RetryInterceptorBuilder;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.retry.RejectAndDontRequeueRecoverer;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.rabbitmq.autoconfigure.SimpleRabbitListenerContainerFactoryConfigurer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import tools.jackson.databind.json.JsonMapper;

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

    private final RabbitMqConfigurationProperties properties;

    RabbitMqMessagingConfiguration(
            final RabbitMqConfigurationProperties properties) {
        this.properties = properties;
    }

    @Bean
    TopicExchange messageExchange() {
        return new TopicExchange(properties.getExchange());
    }

    @Bean
    Queue messageQueue() {
        return QueueBuilder.durable(properties.getQueueName())
                .build();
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
        return new JacksonJsonMessageConverter(
                KnowledgeBaseCreated.class.getPackageName(),
                DocumentRegistered.class.getPackageName(),
                IngestionJobStarted.class.getPackageName(),
                AnswerGenerated.class.getPackageName(),
                DocumentTextExtracted.class.getPackageName(),
                DocumentTextExtractionFailed.class.getPackageName(),
                DocumentVectorIndexed.class.getPackageName(),
                DocumentVectorIndexingFailed.class.getPackageName()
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

        factory.setAdviceChain(RetryInterceptorBuilder.stateless()
                .maxRetries(properties.getRetry().getMaxAttempts() - 1)
                .backOffOptions(2000, 2.0, 10000)
                .recoverer(new RejectAndDontRequeueRecoverer())
                .build());

        return factory;
    }
}
