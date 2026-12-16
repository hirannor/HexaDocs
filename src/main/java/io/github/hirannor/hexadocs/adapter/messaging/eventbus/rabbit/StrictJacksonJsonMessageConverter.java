package io.github.hirannor.hexadocs.adapter.messaging.eventbus.rabbit;

import org.jspecify.annotations.Nullable;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConversionException;

/**
 * A {@link JacksonJsonMessageConverter} that reports every failure to read a message as a
 * {@link MessageConversionException}. The type mapper rejects a type outside the trusted packages with a plain
 * {@link IllegalArgumentException}. That exception could not be told apart from one thrown by an event handler, so
 * the message would be retried like a processing failure instead of being dead-lettered as a poison message.
 */
class StrictJacksonJsonMessageConverter extends JacksonJsonMessageConverter {

    StrictJacksonJsonMessageConverter(final String... trustedPackages) {
        super(trustedPackages);
    }

    @Override
    public Object fromMessage(final Message message, @Nullable final Object conversionHint) {
        try {
            return super.fromMessage(message, conversionHint);
        } catch (final IllegalArgumentException e) {
            throw new MessageConversionException("Failed to convert message: " + e.getMessage(), e);
        }
    }
}
