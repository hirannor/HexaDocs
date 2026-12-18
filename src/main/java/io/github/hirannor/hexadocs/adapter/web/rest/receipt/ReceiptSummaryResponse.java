package io.github.hirannor.hexadocs.adapter.web.rest.receipt;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * A receipt in a list. {@code duplicateOf} is the receipt a suspected or confirmed duplicate repeats, otherwise
 * {@code null}; {@code reviewedAt} is {@code null} until a person has reviewed the receipt.
 */
public record ReceiptSummaryResponse(String id, String documentId, String knowledgeBaseId, String merchantName,
                                     LocalDate purchaseDate, String currency, BigDecimal total,
                                     String validationStatus, String duplicateStatus, String duplicateOf,
                                     boolean reviewed, Instant reviewedAt) {
}
