package io.github.hirannor.hexadocs.domain.receipt;

/**
 * Whether a receipt repeats a receipt stored earlier in the same knowledge base, as decided by the deterministic
 * rules of the {@link ReceiptDuplicateDetector}. A duplicate keeps its document and its data; only the status and
 * the reference to the original are recorded.
 */
public enum ReceiptDuplicateStatus {

    /**
     * Not checked yet. A new receipt starts here and is checked before it is stored, so a stored receipt is
     * {@code PENDING} only if it was stored before duplicate detection existed.
     */
    PENDING,

    /**
     * No earlier receipt of the knowledge base matched.
     */
    UNIQUE,

    /**
     * A different file whose receipt data matches an earlier receipt. It may still be a genuine second purchase, so
     * it is never excluded automatically; it is flagged for review.
     */
    SUSPECTED,

    /**
     * The file content is identical to an earlier receipt's: the same purchase uploaded again. Analytics must not
     * count it.
     */
    CONFIRMED
}
