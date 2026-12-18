package io.github.hirannor.hexadocs.application.receipt.service;

import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobId;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptDuplicateStatus;
import io.github.hirannor.hexadocs.infrastructure.aggregate.ApplicationEvent;
import io.github.hirannor.hexadocs.infrastructure.messaging.MessageId;

/**
 * The receipt's structured data has been stored, together with the ingestion job's structured data progress.
 * {@code duplicateStatus} is the stored receipt's duplicate status, so the next stage can keep a confirmed duplicate
 * out of chat retrieval. It is {@code null} in an event recorded before the status was carried.
 */
public record ReceiptExtracted(MessageId id, IngestionJobId ingestionJobId, DocumentId documentId,
                               KnowledgeBaseId knowledgeBaseId,
                               ReceiptDuplicateStatus duplicateStatus) implements ApplicationEvent {
    public static ReceiptExtracted record(final IngestionJobId ingestionJobId, final DocumentId documentId,
                                          final KnowledgeBaseId knowledgeBaseId,
                                          final ReceiptDuplicateStatus duplicateStatus) {
        return new ReceiptExtracted(MessageId.generate(), ingestionJobId, documentId, knowledgeBaseId,
                duplicateStatus);
    }

    /**
     * Whether the receipt is a confirmed duplicate: its file is identical to an earlier receipt's in the same
     * knowledge base.
     *
     * @return {@code true} if the duplicate status is {@link ReceiptDuplicateStatus#CONFIRMED}
     */
    public boolean confirmedDuplicate() {
        return duplicateStatus == ReceiptDuplicateStatus.CONFIRMED;
    }
}
