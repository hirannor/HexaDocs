package io.github.hirannor.hexadocs.domain.receipt;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * A receipt-level discount or other adjustment as printed, for example a coupon or a rounding line.
 *
 * @param description the printed text of the adjustment, or {@code null} when none is printed
 * @param amount      the printed amount, with the sign as printed
 */
public record ReceiptAdjustment(String description, BigDecimal amount) {

    public ReceiptAdjustment {
        Objects.requireNonNull(amount, "Receipt adjustment amount can't be null");
    }

    public static ReceiptAdjustment of(final String description, final BigDecimal amount) {
        return new ReceiptAdjustment(description, amount);
    }
}
