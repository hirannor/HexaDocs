package io.github.hirannor.hexadocs.domain.receipt;

/**
 * The kind of problem a {@link ReceiptValidationFinding} reports.
 */
public enum ReceiptValidationCode {

    /** The merchant name is not printed or blank. */
    MISSING_MERCHANT,

    /** The purchase date is not printed, or can't be read unambiguously (its day and month order is open). */
    MISSING_PURCHASE_DATE,

    /** The currency is not printed. */
    MISSING_CURRENCY,

    /** The receipt total is not printed. */
    MISSING_TOTAL,

    /** The purchase date is after the day of the validation. */
    PURCHASE_DATE_IN_FUTURE,

    /** A line item has no printed line total, so the receipt can't be reconciled. */
    LINE_TOTAL_MISSING,

    /** A line's total does not match its quantity and unit price. */
    LINE_TOTAL_MISMATCH,

    /** The receipt total does not match its line totals, adjustments and taxes. */
    TOTAL_MISMATCH
}
