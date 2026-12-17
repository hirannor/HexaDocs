package io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.mapping;

import io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.ReceiptValidationStatusEntity;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptValidationStatus;

import java.util.function.Function;

public class ReceiptValidationStatusToEntityMapper
        implements Function<ReceiptValidationStatus, ReceiptValidationStatusEntity> {

    @Override
    public ReceiptValidationStatusEntity apply(final ReceiptValidationStatus domain) {
        if (domain == null) return null;

        return switch (domain) {
            case PENDING -> ReceiptValidationStatusEntity.PENDING;
            case VALID -> ReceiptValidationStatusEntity.VALID;
            case NEEDS_REVIEW -> ReceiptValidationStatusEntity.NEEDS_REVIEW;
        };
    }
}
