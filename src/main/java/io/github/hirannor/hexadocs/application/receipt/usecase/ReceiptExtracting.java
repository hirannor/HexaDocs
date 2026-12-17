package io.github.hirannor.hexadocs.application.receipt.usecase;

/**
 * Provides the use case for extracting and storing the structured data of a receipt.
 */
public interface ReceiptExtracting {

    /**
     * Extracts the printed values of a classified receipt from its extracted text and stores them. Never throws: a
     * success is published as {@code ReceiptExtracted}, a failure as {@code ReceiptExtractionFailed}. If the job's
     * structured data is already stored (a redelivered or re-driven run), nothing is extracted again and
     * {@code ReceiptExtracted} is published again, so the pipeline continues from the stored receipt.
     *
     * @param command the receipt document and its ingestion job
     */
    void extract(ExtractReceipt command);
}
