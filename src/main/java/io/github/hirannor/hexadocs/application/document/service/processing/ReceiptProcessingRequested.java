package io.github.hirannor.hexadocs.application.document.service.processing;

import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobId;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;
import io.github.hirannor.hexadocs.infrastructure.aggregate.ApplicationEvent;
import io.github.hirannor.hexadocs.infrastructure.messaging.MessageId;

/**
 * A classified document is a receipt and is handed over for receipt processing. Published by the document context's
 * receipt strategy, so the document context depends on no use case of the receipt context.
 */
public record ReceiptProcessingRequested(MessageId id, IngestionJobId ingestionJobId, DocumentId documentId,
                                         KnowledgeBaseId knowledgeBaseId) implements ApplicationEvent {
    public static ReceiptProcessingRequested record(final IngestionJobId ingestionJobId, final DocumentId documentId,
                                                    final KnowledgeBaseId knowledgeBaseId) {
        return new ReceiptProcessingRequested(MessageId.generate(), ingestionJobId, documentId, knowledgeBaseId);
    }
}
