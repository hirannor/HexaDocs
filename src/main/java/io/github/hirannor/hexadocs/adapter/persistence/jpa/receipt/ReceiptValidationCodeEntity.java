package io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt;

public enum ReceiptValidationCodeEntity {
    MISSING_MERCHANT,
    MISSING_PURCHASE_DATE,
    MISSING_CURRENCY,
    MISSING_TOTAL,
    PURCHASE_DATE_IN_FUTURE,
    LINE_TOTAL_MISSING,
    LINE_TOTAL_MISMATCH,
    TOTAL_MISMATCH
}
