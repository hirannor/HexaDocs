package io.github.hirannor.hexadocs.domain.receipt;

/**
 * A review action doesn't fit the receipt's current state, for example resolving a receipt that is not a suspected
 * duplicate.
 */
public class ReceiptReviewConflict extends RuntimeException {
    public ReceiptReviewConflict(final String message) {
        super(message);
    }
}
