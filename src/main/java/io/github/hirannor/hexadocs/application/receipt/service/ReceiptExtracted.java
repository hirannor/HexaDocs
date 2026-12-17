package io.github.hirannor.hexadocs.application.receipt.service;

import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobId;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;
import io.github.hirannor.hexadocs.infrastructure.aggregate.ApplicationEvent;
import io.github.hirannor.hexadocs.infrastructure.messaging.MessageId;

/**
 * The receipt's structured data has been stored, together with the ingestion job's structured data progress.
 */
public record ReceiptExtracted(MessageId id, IngestionJobId ingestionJobId, DocumentId documentId,
                               KnowledgeBaseId knowledgeBaseId) implements ApplicationEvent {
    public static ReceiptExtracted record(final IngestionJobId ingestionJobId, final DocumentId documentId,
                                          final KnowledgeBaseId knowledgeBaseId) {
        return new ReceiptExtracted(MessageId.generate(), ingestionJobId, documentId, knowledgeBaseId);
    }
}
