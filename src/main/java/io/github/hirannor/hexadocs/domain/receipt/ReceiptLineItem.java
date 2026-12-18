package io.github.hirannor.hexadocs.domain.receipt;

import io.github.hirannor.hexadocs.domain.product.NormalizedProduct;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * A purchased item as printed on a receipt. Every amount is a printed value and is {@code null} when it is not
 * printed; none of them is calculated from the others.
 *
 * @param description the item text as printed
 * @param quantity    the printed quantity or weight
 * @param unitPrice   the printed price of one unit
 * @param discount    the printed discount of this line
 * @param lineTotal   the printed amount of this line
 * @param product     the normalized product and category the printed description stands for, or {@code null} while
 *                    the item is not normalized
 */
public record ReceiptLineItem(String description, BigDecimal quantity, BigDecimal unitPrice, BigDecimal discount,
                              BigDecimal lineTotal, NormalizedProduct product) {

    public ReceiptLineItem {
        if (description == null || description.isBlank()) {
            throw new IllegalArgumentException("Receipt line item description can't be null or blank");
        }
    }

    /**
     * A printed item that is not normalized yet.
     */
    public static ReceiptLineItem of(final String description, final BigDecimal quantity, final BigDecimal unitPrice,
                                     final BigDecimal discount, final BigDecimal lineTotal) {
        return new ReceiptLineItem(description, quantity, unitPrice, discount, lineTotal, null);
    }

    /**
     * A printed item with its normalized product, or {@code null} if it is not normalized.
     */
    public static ReceiptLineItem of(final String description, final BigDecimal quantity, final BigDecimal unitPrice,
                                     final BigDecimal discount, final BigDecimal lineTotal,
                                     final NormalizedProduct product) {
        return new ReceiptLineItem(description, quantity, unitPrice, discount, lineTotal, product);
    }

    /**
     * The same printed item, normalized to the given product. Every printed value stays as it is.
     */
    public ReceiptLineItem normalizedTo(final NormalizedProduct normalized) {
        return new ReceiptLineItem(description, quantity, unitPrice, discount, lineTotal,
                Objects.requireNonNull(normalized));
    }

    /**
     * Whether the item has a normalized product.
     */
    public boolean normalized() {
        return product != null;
    }
}
