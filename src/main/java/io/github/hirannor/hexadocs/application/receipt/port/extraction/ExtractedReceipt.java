package io.github.hirannor.hexadocs.application.receipt.port.extraction;

import io.github.hirannor.hexadocs.domain.receipt.ReceiptAdjustment;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptLineItem;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptTax;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Currency;
import java.util.List;
import java.util.Objects;

/**
 * The printed values of a receipt, as extracted from its text. A value that is not printed is {@code null}; the lists
 * are never {@code null}.
 */
public record ExtractedReceipt(String merchantName, LocalDate purchaseDate, LocalTime purchaseTime,
                               Currency currency, List<ReceiptLineItem> lineItems,
                               List<ReceiptAdjustment> adjustments, List<ReceiptTax> taxes, BigDecimal total) {

    public ExtractedReceipt {
        lineItems = List.copyOf(Objects.requireNonNull(lineItems));
        adjustments = List.copyOf(Objects.requireNonNull(adjustments));
        taxes = List.copyOf(Objects.requireNonNull(taxes));
    }
}
