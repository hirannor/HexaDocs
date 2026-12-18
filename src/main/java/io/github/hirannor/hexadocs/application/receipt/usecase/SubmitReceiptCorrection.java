package io.github.hirannor.hexadocs.application.receipt.usecase;

import io.github.hirannor.hexadocs.domain.receipt.ReceiptId;
import io.github.hirannor.hexadocs.infrastructure.aggregate.Command;
import io.github.hirannor.hexadocs.infrastructure.aggregate.CommandId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Currency;
import java.util.List;
import java.util.Objects;

/**
 * A person's corrected printed values of a receipt: all header values and all line items, replacing the stored ones.
 * Values the receipt doesn't print are {@code null}.
 */
public record SubmitReceiptCorrection(CommandId id, ReceiptId receiptId, String merchantName, LocalDate purchaseDate,
                                      LocalTime purchaseTime, Currency currency, List<CorrectedLineItem> lineItems,
                                      BigDecimal total) implements Command {

    public SubmitReceiptCorrection {
        Objects.requireNonNull(receiptId);
        Objects.requireNonNull(lineItems);
    }

    public static SubmitReceiptCorrection issue(final ReceiptId receiptId, final String merchantName,
                                                final LocalDate purchaseDate, final LocalTime purchaseTime,
                                                final Currency currency, final List<CorrectedLineItem> lineItems,
                                                final BigDecimal total) {
        return new SubmitReceiptCorrection(CommandId.generate(), receiptId, merchantName, purchaseDate,
                purchaseTime, currency, lineItems, total);
    }

    /**
     * A corrected line item. Its product is not part of the correction.
     */
    public record CorrectedLineItem(String description, BigDecimal quantity, BigDecimal unitPrice, BigDecimal discount,
                                    BigDecimal lineTotal) {
    }
}
