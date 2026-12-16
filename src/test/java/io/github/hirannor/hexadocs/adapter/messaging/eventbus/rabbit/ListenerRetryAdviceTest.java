package io.github.hirannor.hexadocs.adapter.messaging.eventbus.rabbit;

import org.aopalliance.intercept.MethodInterceptor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.retry.MessageRecoverer;
import org.springframework.amqp.rabbit.support.ListenerExecutionFailedException;
import org.springframework.amqp.support.converter.MessageConversionException;
import org.springframework.aop.framework.ProxyFactory;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Exercises the listener's retry advice as configured, around a listener invocation that fails.
 */
class ListenerRetryAdviceTest {

    private static final int MAX_ATTEMPTS = 3;

    private final Message message = new Message(new byte[0], new MessageProperties());
    private final AtomicInteger attempts = new AtomicInteger();

    private MessageRecoverer recoverer;

    @BeforeEach
    void setUp() {
        recoverer = mock(MessageRecoverer.class);
    }

    @Test
    void processingFailureIsRetriedThenRecovered() {
        final ListenerExecutionFailedException failure = new ListenerExecutionFailedException("Listener threw",
                new IllegalStateException("Job not found"), message);

        listenerFailingWith(failure).invoke(null, message);

        assertThat(attempts).hasValue(MAX_ATTEMPTS);
        verify(recoverer).recover(same(message), same(failure));
    }

    @Test
    void poisonMessageIsRecoveredAfterOneAttempt() {
        final ListenerExecutionFailedException failure = new ListenerExecutionFailedException(
                "Failed to convert message", new MessageConversionException("not json"), message);

        listenerFailingWith(failure).invoke(null, message);

        assertThat(attempts).hasValue(1);
        verify(recoverer).recover(same(message), same(failure));
    }

    @Test
    void successIsNotRecovered() {
        listenerFailingWith(null).invoke(null, message);

        assertThat(attempts).hasValue(1);
        verify(recoverer, never()).recover(any(Message.class), any());
    }

    private Listener listenerFailingWith(final RuntimeException failure) {
        final Listener target = (channel, received) -> {
            attempts.incrementAndGet();

            if (failure != null) {
                throw failure;
            }
        };

        final MethodInterceptor advice =
                RabbitMqMessagingConfiguration.retryAdvice(MAX_ATTEMPTS, Duration.ofMillis(1), recoverer);

        final ProxyFactory proxy = new ProxyFactory(target);
        proxy.addInterface(Listener.class);
        proxy.addAdvice(advice);

        return (Listener) proxy.getProxy();
    }

    /**
     * Same shape as the container's advised invocation: the channel, then the message.
     */
    interface Listener {
        void invoke(Object channel, Message message);
    }
}
