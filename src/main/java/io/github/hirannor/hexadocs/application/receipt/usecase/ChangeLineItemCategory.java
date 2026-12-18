package io.github.hirannor.hexadocs.application.receipt.usecase;

import io.github.hirannor.hexadocs.domain.product.ProductCategoryCode;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptId;
import io.github.hirannor.hexadocs.infrastructure.aggregate.Command;
import io.github.hirannor.hexadocs.infrastructure.aggregate.CommandId;

import java.util.Objects;

/**
 * @param lineNumber  the 1-based number of the line item on the receipt
 * @param category    the category to file it under
 * @param productName the normalized product name, or {@code null} to keep the line's current one
 */
public record ChangeLineItemCategory(CommandId id, ReceiptId receiptId, int lineNumber, ProductCategoryCode category,
                                     String productName) implements Command {

    public ChangeLineItemCategory {
        Objects.requireNonNull(receiptId);
        Objects.requireNonNull(category);
    }

    public static ChangeLineItemCategory issue(final ReceiptId receiptId, final int lineNumber,
                                               final ProductCategoryCode category, final String productName) {
        return new ChangeLineItemCategory(CommandId.generate(), receiptId, lineNumber, category, productName);
    }
}
