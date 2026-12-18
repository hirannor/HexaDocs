package io.github.hirannor.hexadocs.application.receipt.usecase;

import io.github.hirannor.hexadocs.domain.receipt.Receipt;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptNotFound;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptReviewConflict;

/**
 * Provides the use cases for deciding whether a suspected duplicate receipt is one. Each one records the receipt as
 * reviewed. Nothing is deleted, and the receipt's document and chat index are not touched.
 */
public interface ReceiptDuplicateResolving {

    /**
     * Confirms that the suspected duplicate repeats the receipt it refers to: it becomes {@code CONFIRMED}, and
     * analytics must not count it.
     *
     * @param command the receipt
     * @return the changed receipt
     * @throws ReceiptNotFound       if there is no such receipt
     * @throws ReceiptReviewConflict if the receipt is not a suspected duplicate
     */
    Receipt confirmDuplicate(ResolveReceiptDuplicate command);

    /**
     * Dismisses the suspicion: the receipt is a purchase of its own, becomes {@code UNIQUE} and no longer refers to
     * the receipt it was suspected of repeating.
     *
     * @param command the receipt
     * @return the changed receipt
     * @throws ReceiptNotFound       if there is no such receipt
     * @throws ReceiptReviewConflict if the receipt is not a suspected duplicate
     */
    Receipt dismissDuplicate(ResolveReceiptDuplicate command);
}
