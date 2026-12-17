package io.github.hirannor.hexadocs.domain.receipt;

/**
 * Whether a receipt's printed values passed the deterministic checks of the {@link ReceiptValidator}.
 */
public enum ReceiptValidationStatus {

    /**
     * Not validated yet. A new receipt starts here and is validated before it is stored, so a stored receipt is
     * {@code PENDING} only if it was never validated.
     */
    PENDING,

    /**
     * Every check passed: the required fields are present and the printed figures reconcile.
     */
    VALID,

    /**
     * At least one check produced a finding. The receipt is kept as extracted, and the findings say what to look at.
     */
    NEEDS_REVIEW
}
