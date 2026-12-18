package io.github.hirannor.hexadocs.application.receipt.usecase;

import io.github.hirannor.hexadocs.domain.product.ProductCategory;
import io.github.hirannor.hexadocs.domain.receipt.Receipt;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptFilter;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptId;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptNotFound;

import java.util.List;

/**
 * Provides the use case for looking at stored receipts, mainly to find those that need a person's attention.
 */
public interface ReceiptDisplaying {

    /**
     * Lists the receipts that match the filter, latest stored first.
     *
     * @param filter the criteria; a {@code null} criterion matches any value
     * @return the matching receipts, empty if there are none
     */
    List<Receipt> displayAll(ReceiptFilter filter);

    /**
     * Shows one receipt with its line items, adjustments, taxes and validation findings.
     *
     * @param receiptId the identifier of the receipt
     * @return the receipt
     * @throws ReceiptNotFound if there is no such receipt
     */
    Receipt displayBy(ReceiptId receiptId);

    /**
     * Lists the product categories a line item can be filed under.
     *
     * @return the categories ordered by code
     */
    List<ProductCategory> displayCategories();
}
