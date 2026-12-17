package io.github.hirannor.hexadocs.domain.receipt;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * A tax amount as printed on a receipt.
 *
 * @param label  the printed tax label or code, for example {@code VAT A}, or {@code null} when none is printed
 * @param rate   the printed rate in percent, or {@code null} when none is printed
 * @param amount the printed tax amount
 */
public record ReceiptTax(String label, BigDecimal rate, BigDecimal amount) {

    public ReceiptTax {
        Objects.requireNonNull(amount, "Receipt tax amount can't be null");
    }

    public static ReceiptTax of(final String label, final BigDecimal rate, final BigDecimal amount) {
        return new ReceiptTax(label, rate, amount);
    }
}
