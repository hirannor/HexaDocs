package io.github.hirannor.hexadocs.domain.receipt;

import java.util.Objects;

/**
 * One problem found while validating a receipt.
 *
 * @param code       the kind of problem
 * @param lineNumber the 1-based number of the line item the problem is about, or {@code null} for a problem of the
 *                   receipt as a whole
 * @param message    a human-readable explanation that names the figures involved
 */
public record ReceiptValidationFinding(ReceiptValidationCode code, Integer lineNumber, String message) {

    public ReceiptValidationFinding {
        Objects.requireNonNull(code, "Receipt validation finding code can't be null");

        if (message == null || message.isBlank()) {
            throw new IllegalArgumentException("Receipt validation finding message can't be null or blank");
        }

        if (lineNumber != null && lineNumber < 1) {
            throw new IllegalArgumentException("Receipt validation finding line number starts at 1");
        }
    }

    public static ReceiptValidationFinding of(final ReceiptValidationCode code, final Integer lineNumber,
                                              final String message) {
        return new ReceiptValidationFinding(code, lineNumber, message);
    }
}
