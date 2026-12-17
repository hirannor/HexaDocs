package io.github.hirannor.hexadocs.application.receipt.port.extraction;

/**
 * Extracts the printed values of a receipt from its extracted text.
 */
public interface ReceiptExtractor {

    /**
     * Extracts the receipt's printed values. Values that are not printed are {@code null} or empty lists; no value is
     * calculated from the others.
     *
     * @param text the receipt's extracted text
     * @return the printed values
     * @throws RuntimeException if the extractor cannot be reached, or its output is not a structurally valid receipt,
     *                          so the caller can fail the stage
     */
    ExtractedReceipt extract(final String text);
}
