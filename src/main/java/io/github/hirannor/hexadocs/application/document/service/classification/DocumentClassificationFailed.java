package io.github.hirannor.hexadocs.application.document.service.classification;

import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobId;
import io.github.hirannor.hexadocs.infrastructure.aggregate.ApplicationEvent;
import io.github.hirannor.hexadocs.infrastructure.messaging.MessageId;

public record DocumentClassificationFailed(MessageId id, IngestionJobId ingestionJobId,
                                          String error) implements ApplicationEvent {
    public static DocumentClassificationFailed record(final IngestionJobId ingestionJobId, final String error) {
        return new DocumentClassificationFailed(MessageId.generate(), ingestionJobId, error);
    }
}
