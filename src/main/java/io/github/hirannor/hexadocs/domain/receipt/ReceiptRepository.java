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
     * Finds a receipt with its line items, adjustments, taxes and validation findings in their stored order. Reads
     * without a lock.
     *
     * @param receiptId the identifier of the receipt
     * @return the receipt, or empty if there is none
     */
    Optional<Receipt> findById(final ReceiptId receiptId);

    /**
     * Finds a receipt like {@link #findById(ReceiptId)} and locks its row until the caller's transaction ends, so a
     * review that changes the receipt does not interleave with another one. Needs a transaction.
     *
     * @param receiptId the identifier of the receipt
     * @return the receipt, or empty if there is none
     */
    Optional<Receipt> findByIdForUpdate(final ReceiptId receiptId);

    /**
     * Finds the receipts that match every criterion of the filter, with their line items, adjustments, taxes and
     * validation findings. Reads without a lock.
     *
     * @param filter the criteria; a {@code null} criterion matches any value
     * @return the receipts, latest stored first, empty if there are none
     */
    List<Receipt> findAll(final ReceiptFilter filter);

    /**
     * Stores the changes of a receipt that was stored before: its header values, status, duplicate reference, review
     * time, line items and validation findings replace the stored ones. The identity, document, knowledge base and
     * file fingerprint are not changed, and neither are its adjustments and taxes. Needs a transaction.
     *
     * @param receipt the receipt to update; it must have been stored
     * @throws ReceiptNotFound if no receipt with its identifier is stored
     */
    void update(final Receipt receipt);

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
