package io.github.hirannor.hexadocs.application.receipt.usecase;

import io.github.hirannor.hexadocs.domain.receipt.Receipt;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptNotFound;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptReviewConflict;

/**
 * Provides the use cases for correcting a receipt's data. Each one records the receipt as reviewed.
 */
public interface ReceiptCorrecting {

    /**
     * Replaces the receipt's printed header values and line items with the corrected ones and validates the receipt
     * again, so a receipt whose findings are resolved becomes {@code VALID}. Adjustments, taxes and the duplicate
     * status are not changed, and the duplicate check is not repeated. Each line keeps the product of the earlier line
     * with the same description; any other line gets the stored mapping's product, or its description under category
     * {@code OTHER} if there is none.
     *
     * @param command the receipt and its corrected values
     * @return the corrected receipt
     * @throws ReceiptNotFound          if there is no such receipt
     * @throws IllegalArgumentException if the corrected receipt has neither line items nor a total, or a line has no
     *                                  description
     */
    Receipt correct(SubmitReceiptCorrection command);

    /**
     * Files a line item, and every line of the receipt with the same printed name, under another category, and makes
     * it the stored mapping for that name at the receipt's merchant (or at any merchant if no merchant is printed), so
     * later receipts use it.
     *
     * @param command the receipt, the line and the category
     * @return the changed receipt
     * @throws ReceiptNotFound          if there is no such receipt
     * @throws IllegalArgumentException if the receipt has no such line, or the category is not a known one
     * @throws ReceiptReviewConflict    if the receipt's line items are not normalized
     */
    Receipt changeCategory(ChangeLineItemCategory command);
}
