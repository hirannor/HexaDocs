package io.github.hirannor.hexadocs.adapter.messaging.eventbus.rabbit;

import org.springframework.amqp.listener.ConditionalRejectingErrorHandler;
import org.springframework.amqp.listener.FatalExceptionStrategy;

import java.util.function.Predicate;

/**
 * Tells listener failures caused by the message itself (poison messages) from failures of its processing. A poison
 * message, for example an unparsable body or a type that is not trusted, fails the same way on every attempt, so it
 * is not retried but dead-lettered at once. Every other failure is retried.
 * <p>
 * Poison messages are recognized as conversion failures. {@link StrictJacksonJsonMessageConverter} makes sure every
 * failure to read a message, an untrusted type included, surfaces as one.
 */
class PoisonMessageClassifier implements Predicate<Throwable> {

    private final FatalExceptionStrategy conversionFailures;

    PoisonMessageClassifier() {
        this.conversionFailures = new ConditionalRejectingErrorHandler.DefaultExceptionStrategy();
    }

    /**
     * @param failure the exception the listener invocation threw
     * @return {@code true} if the message cannot be processed at all
     */
    @Override
    public boolean test(final Throwable failure) {
        return conversionFailures.isFatal(failure);
    }
}
