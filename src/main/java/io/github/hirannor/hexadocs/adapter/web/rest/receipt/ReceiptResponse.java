package io.github.hirannor.hexadocs.adapter.web.rest.receipt;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * A receipt with everything stored for it. Every printed value is {@code null} when the receipt doesn't print it. A
 * line item's {@code productName} and {@code categoryCode} are {@code null} for a receipt stored before product
 * normalization existed.
 */
public record ReceiptResponse(String id, String documentId, String knowledgeBaseId, String merchantName,
                              LocalDate purchaseDate, LocalTime purchaseTime, String currency, BigDecimal total,
                              List<LineItem> lineItems, List<Adjustment> adjustments, List<Tax> taxes,
                              String validationStatus, List<Finding> validationFindings, String duplicateStatus,
                              String duplicateOf, boolean reviewed, Instant reviewedAt) {

    public record LineItem(int lineNumber, String description, BigDecimal quantity, BigDecimal unitPrice,
                           BigDecimal discount, BigDecimal lineTotal, String productName, String categoryCode) {
    }

    public record Adjustment(String description, BigDecimal amount) {
    }

    public record Tax(String label, BigDecimal rate, BigDecimal amount) {
    }

    public record Finding(String code, Integer lineNumber, String message) {
    }
}
