package io.github.hirannor.hexadocs.adapter.messaging.eventbus.rabbit;

import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.document.events.DocumentRegistered;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;
import io.github.hirannor.hexadocs.infrastructure.messaging.MessageId;
import io.github.hirannor.hexadocs.infrastructure.messaging.outbox.OutboxMessage;
import io.github.hirannor.hexadocs.infrastructure.messaging.outbox.OutboxRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.amqp.AmqpConnectException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.core.ReturnedMessage;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.DefaultJacksonJavaTypeMapper;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.net.ConnectException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.function.BiConsumer;

import static io.github.hirannor.hexadocs.adapter.messaging.eventbus.rabbit.RabbitMqMessagingConfiguration.MESSAGE_QUEUE_RK;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OutboxRelayTest {

    private static final String EXCHANGE = "messages.exchange";
    private static final int BATCH_SIZE = 10;

    private final OutboxConfigurationProperties settings = new OutboxConfigurationProperties(
            new OutboxConfigurationProperties.Relay(Duration.ofSeconds(1), BATCH_SIZE, Duration.ofMillis(100)),
            new OutboxConfigurationProperties.Backoff(Duration.ofSeconds(2), 2.0, Duration.ofMinutes(5)),
            new OutboxConfigurationProperties.Cleanup(Duration.ofHours(1), Duration.ofDays(7)));

    private OutboxRepository outbox;
    private RabbitTemplate rabbitTemplate;
    private PlatformTransactionManager transactionManager;
    private JacksonJsonMessageConverter converter;
    private OutboxRelay relay;

    @BeforeEach
    void setUp() {
        outbox = mock(OutboxRepository.class);
        rabbitTemplate = mock(RabbitTemplate.class);
        transactionManager = mock(PlatformTransactionManager.class);
        when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());

        final RabbitMqConfigurationProperties rabbitProperties = new RabbitMqConfigurationProperties();
        rabbitProperties.setExchange(EXCHANGE);

        converter = new RabbitMqMessagingConfiguration(rabbitProperties).messageConverter();
        relay = new OutboxRelay(outbox, rabbitTemplate, rabbitProperties, settings, transactionManager);
    }

    @Test
    void ackedRowsAreMarkedPublishedInInsertionOrder() {
        final OutboxMessage first = row(1L, 0);
        final OutboxMessage second = row(6L, 0);
        givenPending(first, second);
        givenBroker((message, correlation) -> correlation.getFuture().complete(new CorrelationData.Confirm(true, null)));

        relay.relay();

        final InOrder order = inOrder(rabbitTemplate, outbox, transactionManager);
        order.verify(outbox).claimPending(any(), eq(BATCH_SIZE));
        order.verify(rabbitTemplate).send(eq(EXCHANGE), eq(MESSAGE_QUEUE_RK), any(Message.class),
                any(CorrelationData.class));
        order.verify(outbox).markPublished(eq(1L), any());
        order.verify(rabbitTemplate).send(eq(EXCHANGE), eq(MESSAGE_QUEUE_RK), any(Message.class),
                any(CorrelationData.class));
        order.verify(outbox).markPublished(eq(6L), any());
        order.verify(transactionManager).commit(any());
        verify(outbox, never()).markFailed(anyLong(), anyInt(), any(), anyString());
    }

    @Test
    void nackKeepsRowPendingAndStopsTheBatch() {
        givenPending(row(1L, 0), row(6L, 0));
        givenBroker((message, correlation) ->
                correlation.getFuture().complete(new CorrelationData.Confirm(false, "queue full")));

        relay.relay();

        verify(outbox).markFailed(eq(1L), eq(1), any(), contains("nack"));
        verify(outbox, never()).markPublished(anyLong(), any());
        verify(rabbitTemplate, times(1)).send(anyString(), anyString(), any(Message.class), any(CorrelationData.class));
    }

    @Test
    void confirmTimeoutKeepsRowPending() {
        givenPending(row(1L, 0));

        relay.relay();

        verify(outbox).markFailed(eq(1L), eq(1), any(), contains("timed out"));
        verify(outbox, never()).markPublished(anyLong(), any());
    }

    @Test
    void unroutableReturnKeepsRowPendingEvenWhenAcked() {
        givenPending(row(1L, 0));
        givenBroker((message, correlation) -> {
            correlation.setReturned(new ReturnedMessage(message, 312, "NO_ROUTE", EXCHANGE, MESSAGE_QUEUE_RK));
            correlation.getFuture().complete(new CorrelationData.Confirm(true, null));
        });

        relay.relay();

        verify(outbox).markFailed(eq(1L), eq(1), any(), contains("NO_ROUTE"));
        verify(outbox, never()).markPublished(anyLong(), any());
    }

    @Test
    void sendFailureKeepsRowPending() {
        givenPending(row(1L, 0));
        doThrow(new AmqpConnectException(new ConnectException("Connection refused")))
                .when(rabbitTemplate).send(anyString(), anyString(), any(Message.class), any(CorrelationData.class));

        relay.relay();

        verify(outbox).markFailed(eq(1L), eq(1), any(), contains("Connection refused"));
    }

    @Test
    void repeatedFailureIncrementsAttemptsAndBacksOffExponentially() {
        givenPending(row(1L, 2));
        givenBroker((message, correlation) ->
                correlation.getFuture().complete(new CorrelationData.Confirm(false, "nack")));

        final Instant before = Instant.now();
        relay.relay();
        final Instant after = Instant.now();

        final ArgumentCaptor<Instant> nextAttemptAt = ArgumentCaptor.forClass(Instant.class);
        verify(outbox).markFailed(eq(1L), eq(3), nextAttemptAt.capture(), anyString());
        assertThat(nextAttemptAt.getValue()).isBetween(before.plusSeconds(8), after.plusSeconds(8));
    }

    @Test
    void relayedMessageKeepsMessageIdAndDeserializesToTheOriginalEvent() {
        final DocumentRegistered event =
                DocumentRegistered.record(DocumentId.generate(), KnowledgeBaseId.generate(), "doc.pdf");
        final String payload =
                new String(converter.toMessage(event, new MessageProperties()).getBody(), StandardCharsets.UTF_8);
        givenPending(new OutboxMessage(1L, event.id(), DocumentRegistered.class.getName(), payload, 0));
        givenBroker((message, correlation) -> correlation.getFuture().complete(new CorrelationData.Confirm(true, null)));

        relay.relay();

        final ArgumentCaptor<Message> sent = ArgumentCaptor.forClass(Message.class);
        final ArgumentCaptor<CorrelationData> correlation = ArgumentCaptor.forClass(CorrelationData.class);
        verify(rabbitTemplate).send(eq(EXCHANGE), eq(MESSAGE_QUEUE_RK), sent.capture(), correlation.capture());

        final MessageProperties properties = sent.getValue().getMessageProperties();
        assertThat(properties.getMessageId()).isEqualTo(event.id().asText());
        assertThat(correlation.getValue().getId()).isEqualTo(event.id().asText());
        assertThat((String) properties.getHeader(DefaultJacksonJavaTypeMapper.DEFAULT_CLASSID_FIELD_NAME))
                .isEqualTo(DocumentRegistered.class.getName());
        assertThat(converter.fromMessage(sent.getValue())).isEqualTo(event);
    }

    private void givenPending(final OutboxMessage... rows) {
        when(outbox.claimPending(any(), eq(BATCH_SIZE))).thenReturn(List.of(rows));
    }

    private void givenBroker(final BiConsumer<Message, CorrelationData> broker) {
        doAnswer(invocation -> {
            broker.accept(invocation.getArgument(2), invocation.getArgument(3));
            return null;
        }).when(rabbitTemplate).send(anyString(), anyString(), any(Message.class), any(CorrelationData.class));
    }

    private static OutboxMessage row(final long id, final int attempts) {
        return new OutboxMessage(id, MessageId.from("00000000-0000-0000-0000-00000000000" + id),
                DocumentRegistered.class.getName(), "{}", attempts);
    }
}
