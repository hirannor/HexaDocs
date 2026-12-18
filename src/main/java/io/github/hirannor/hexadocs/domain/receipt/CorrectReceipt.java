package io.github.hirannor.hexadocs.domain.receipt;

import io.github.hirannor.hexadocs.infrastructure.aggregate.Command;
import io.github.hirannor.hexadocs.infrastructure.aggregate.CommandId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Currency;
import java.util.List;
import java.util.Objects;

/**
 * The printed values of a receipt as a person corrected them: the header values and all of the line items, replacing
 * what was extracted. Like extracted values, they are copied from the printed receipt and are {@code null} when not
 * printed.
 */
public record CorrectReceipt(CommandId id, String merchantName, LocalDate purchaseDate, LocalTime purchaseTime,
                             Currency currency, List<ReceiptLineItem> lineItems, BigDecimal total)
        implements Command {

    public CorrectReceipt {
        Objects.requireNonNull(lineItems);
    }

    public static CorrectReceipt issue(final String merchantName, final LocalDate purchaseDate,
                                       final LocalTime purchaseTime, final Currency currency,
                                       final List<ReceiptLineItem> lineItems, final BigDecimal total) {
        return new CorrectReceipt(CommandId.generate(), merchantName, purchaseDate, purchaseTime, currency,
                lineItems, total);
    }
}
