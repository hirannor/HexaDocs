package io.github.hirannor.hexadocs.domain.receipt;

import java.util.List;
import java.util.Objects;

/**
 * The outcome of validating a receipt: {@link ReceiptValidationStatus#VALID} without findings, or
 * {@link ReceiptValidationStatus#NEEDS_REVIEW} with at least one.
 *
 * @param status   the resulting status, never {@link ReceiptValidationStatus#PENDING}
 * @param findings what was found, empty exactly when the status is {@code VALID}
 */
public record ReceiptValidation(ReceiptValidationStatus status, List<ReceiptValidationFinding> findings) {

    public ReceiptValidation {
        Objects.requireNonNull(status, "Receipt validation status can't be null");
        findings = List.copyOf(Objects.requireNonNull(findings, "Receipt validation findings can't be null"));

        if (status == ReceiptValidationStatus.PENDING) {
            throw new IllegalArgumentException("A receipt validation outcome can't be PENDING");
        }

        if ((status == ReceiptValidationStatus.VALID) != findings.isEmpty()) {
            throw new IllegalArgumentException("A receipt is VALID exactly when it has no findings");
        }
    }

    public static ReceiptValidation of(final List<ReceiptValidationFinding> findings) {
        return new ReceiptValidation(
                findings.isEmpty() ? ReceiptValidationStatus.VALID : ReceiptValidationStatus.NEEDS_REVIEW, findings);
    }
}
