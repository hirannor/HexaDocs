package io.github.hirannor.hexadocs.adapter.messaging.eventbus.rabbit;

import io.github.hirannor.hexadocs.infrastructure.messaging.Message;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;

@Component
class RabbitMqMessageListener {

    private static final Logger LOGGER = LoggerFactory.getLogger(RabbitMqMessageListener.class);

    private final ApplicationEventPublisher internalEvents;

    RabbitMqMessageListener(final ApplicationEventPublisher internalEvents) {
        this.internalEvents = internalEvents;
    }

    @RabbitListener(queues = "${messaging.rabbit.queue}")
    void onMessage(final Message msg,
                   @Header(name = AmqpHeaders.MESSAGE_ID, required = false) final String amqpMessageId) {
        LOGGER.debug("Message received | messageId={} | amqpMessageId={} | type={}", msg.id().asText(),
                amqpMessageId, msg.getClass().getSimpleName());

        internalEvents.publishEvent(msg);
    }
}
