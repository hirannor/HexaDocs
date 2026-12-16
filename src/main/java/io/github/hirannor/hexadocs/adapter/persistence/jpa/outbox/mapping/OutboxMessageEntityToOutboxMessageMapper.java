package io.github.hirannor.hexadocs.adapter.persistence.jpa.outbox.mapping;

import io.github.hirannor.hexadocs.adapter.persistence.jpa.outbox.OutboxMessageEntity;
import io.github.hirannor.hexadocs.infrastructure.messaging.MessageId;
import io.github.hirannor.hexadocs.infrastructure.messaging.outbox.OutboxMessage;

import java.util.function.Function;

public class OutboxMessageEntityToOutboxMessageMapper implements Function<OutboxMessageEntity, OutboxMessage> {

    @Override
    public OutboxMessage apply(final OutboxMessageEntity entity) {
        return new OutboxMessage(entity.getId(), MessageId.from(entity.getMessageId()), entity.getMessageType(),
                entity.getPayload(), entity.getAttempts());
    }
}
