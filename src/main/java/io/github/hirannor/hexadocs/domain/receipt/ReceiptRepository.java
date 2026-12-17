package io.github.hirannor.hexadocs.domain.receipt;

import io.github.hirannor.hexadocs.domain.document.DocumentId;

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
}
