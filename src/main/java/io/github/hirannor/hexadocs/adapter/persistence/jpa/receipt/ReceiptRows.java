package io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt;

import java.util.List;

/**
 * The rows of one receipt across its tables, ordered by line number (findings by finding number).
 */
public record ReceiptRows(ReceiptEntity receipt, List<ReceiptLineItemEntity> lineItems,
                          List<ReceiptAdjustmentEntity> adjustments, List<ReceiptTaxEntity> taxes,
                          List<ReceiptValidationFindingEntity> validationFindings) {
}
