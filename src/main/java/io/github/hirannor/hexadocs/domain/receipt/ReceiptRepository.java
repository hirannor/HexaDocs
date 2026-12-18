package io.github.hirannor.hexadocs.domain.receipt;

import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Stores and loads {@link Receipt} aggregates, the structured values extracted from a receipt document, including
 * their line items, adjustments and taxes. A document has at most one receipt.
 */
public interface ReceiptRepository {

    /**
     * Stores a new receipt with its line items, adjustments and taxes. A document has at most one receipt.
     *
     * @param receipt the receipt to store
     */
    void save(final Receipt receipt);

    /**
     * Finds the receipt extracted from a document, with its line items, adjustments and taxes in their printed order.
     *
     * @param documentId the identifier of the receipt's document
     * @return the receipt, or empty if none has been stored for the document
     */
    Optional<Receipt> findByDocumentId(final DocumentId documentId);

    /**
     * Finds the stored receipts of a knowledge base that a new receipt could duplicate: those extracted from a file
     * with the same content fingerprint, and those with the same purchase date. Each comes with its line items,
     * adjustments and taxes. Reads without a lock: a caller that must not miss a receipt being stored concurrently
     * serializes on the knowledge base first ({@code KnowledgeBaseRepository#findByIdForUpdate}).
     *
     * @param knowledgeBaseId    the knowledge base to search
     * @param contentFingerprint the fingerprint of the new receipt's file
     * @param purchaseDate       the new receipt's purchase date, or {@code null} to match by fingerprint only
     * @return the matching receipts, earliest stored first, empty if there are none
     */
    List<Receipt> findDuplicateCandidates(final KnowledgeBaseId knowledgeBaseId,
                                          final ContentFingerprint contentFingerprint, final LocalDate purchaseDate);
}
