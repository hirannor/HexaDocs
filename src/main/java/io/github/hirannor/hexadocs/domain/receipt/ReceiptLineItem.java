package io.github.hirannor.hexadocs.domain.receipt;

import java.math.BigDecimal;

/**
 * A purchased item as printed on a receipt. Every amount is a printed value and is {@code null} when it is not
 * printed; none of them is calculated from the others.
 *
 * @param description the item text as printed
 * @param quantity    the printed quantity or weight
 * @param unitPrice   the printed price of one unit
 * @param discount    the printed discount of this line
 * @param lineTotal   the printed amount of this line
 */
public record ReceiptLineItem(String description, BigDecimal quantity, BigDecimal unitPrice, BigDecimal discount,
                              BigDecimal lineTotal) {

    public ReceiptLineItem {
        if (description == null || description.isBlank()) {
            throw new IllegalArgumentException("Receipt line item description can't be null or blank");
        }
    }

    public static ReceiptLineItem of(final String description, final BigDecimal quantity, final BigDecimal unitPrice,
                                     final BigDecimal discount, final BigDecimal lineTotal) {
        return new ReceiptLineItem(description, quantity, unitPrice, discount, lineTotal);
    }
}
