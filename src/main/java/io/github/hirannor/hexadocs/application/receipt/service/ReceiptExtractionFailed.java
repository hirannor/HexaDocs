package io.github.hirannor.hexadocs.application.receipt.service;

import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobId;
import io.github.hirannor.hexadocs.infrastructure.aggregate.ApplicationEvent;
import io.github.hirannor.hexadocs.infrastructure.messaging.MessageId;

/**
 * The receipt's structured data could not be extracted or stored.
 */
public record ReceiptExtractionFailed(MessageId id, IngestionJobId ingestionJobId,
                                      String error) implements ApplicationEvent {
    public static ReceiptExtractionFailed record(final IngestionJobId ingestionJobId, final String error) {
        return new ReceiptExtractionFailed(MessageId.generate(), ingestionJobId, error);
    }
}
