package io.github.hirannor.hexadocs.domain.receipt;

import java.util.Objects;

/**
 * The outcome of checking a receipt for duplicates: {@link ReceiptDuplicateStatus#UNIQUE} without an original, or
 * {@link ReceiptDuplicateStatus#SUSPECTED} / {@link ReceiptDuplicateStatus#CONFIRMED} with the receipt it repeats.
 *
 * @param status   the resulting status, never {@link ReceiptDuplicateStatus#PENDING}
 * @param original the earlier receipt this one repeats, {@code null} exactly when the status is {@code UNIQUE}
 */
public record ReceiptDuplication(ReceiptDuplicateStatus status, ReceiptId original) {

    public ReceiptDuplication {
        Objects.requireNonNull(status, "Receipt duplicate status can't be null");

        if (status == ReceiptDuplicateStatus.PENDING) {
            throw new IllegalArgumentException("A duplicate check outcome can't be PENDING");
        }

        if ((status == ReceiptDuplicateStatus.UNIQUE) != (original == null)) {
            throw new IllegalArgumentException("A receipt has an original exactly when it is a duplicate: " + status);
        }
    }

    public static ReceiptDuplication unique() {
        return new ReceiptDuplication(ReceiptDuplicateStatus.UNIQUE, null);
    }

    public static ReceiptDuplication confirmedDuplicateOf(final ReceiptId original) {
        return new ReceiptDuplication(ReceiptDuplicateStatus.CONFIRMED, Objects.requireNonNull(original));
    }

    public static ReceiptDuplication suspectedDuplicateOf(final ReceiptId original) {
        return new ReceiptDuplication(ReceiptDuplicateStatus.SUSPECTED, Objects.requireNonNull(original));
    }
}
