package io.github.hirannor.hexadocs.application.document.service.processing;

import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobId;
import io.github.hirannor.hexadocs.infrastructure.aggregate.ApplicationEvent;
import io.github.hirannor.hexadocs.infrastructure.messaging.MessageId;

/**
 * The processing strategy for a classified document could not be selected or run.
 */
public record DocumentProcessingFailed(MessageId id, IngestionJobId ingestionJobId,
                                       String error) implements ApplicationEvent {
    public static DocumentProcessingFailed record(final IngestionJobId ingestionJobId, final String error) {
        return new DocumentProcessingFailed(MessageId.generate(), ingestionJobId, error);
    }
}
