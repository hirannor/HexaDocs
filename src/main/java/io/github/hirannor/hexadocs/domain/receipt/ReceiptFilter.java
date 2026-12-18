package io.github.hirannor.hexadocs.domain.receipt;

import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;

/**
 * Which receipts to list. Every criterion is optional; {@code null} matches any value.
 *
 * @param knowledgeBaseId  the knowledge base the receipts belong to
 * @param validationStatus the validation status the receipts have
 * @param duplicateStatus  the duplicate status the receipts have
 */
public record ReceiptFilter(KnowledgeBaseId knowledgeBaseId, ReceiptValidationStatus validationStatus,
                            ReceiptDuplicateStatus duplicateStatus) {

    public static ReceiptFilter of(final KnowledgeBaseId knowledgeBaseId,
                                   final ReceiptValidationStatus validationStatus,
                                   final ReceiptDuplicateStatus duplicateStatus) {
        return new ReceiptFilter(knowledgeBaseId, validationStatus, duplicateStatus);
    }
}
