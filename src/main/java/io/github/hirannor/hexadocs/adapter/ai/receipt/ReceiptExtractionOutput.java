package io.github.hirannor.hexadocs.adapter.ai.receipt;

import java.math.BigDecimal;
import java.util.List;

/**
 * The JSON structure the chat model returns for a receipt. Its JSON schema is generated from this record and sent
 * with the prompt. Dates, times and the currency stay text here and are parsed strictly by
 * {@link SpringAiReceiptExtractor}.
 */
record ReceiptExtractionOutput(
        String merchantName,
        String purchaseDate,
        String purchaseTime,
        String currency,
        List<LineItem> lineItems,
        List<Adjustment> adjustments,
        List<Tax> taxes,
        BigDecimal total
) {

    record LineItem(String description, BigDecimal quantity, BigDecimal unitPrice, BigDecimal discount,
                    BigDecimal lineTotal) {
    }

    record Adjustment(String description, BigDecimal amount) {
    }

    record Tax(String label, BigDecimal rate, BigDecimal amount) {
    }
}
