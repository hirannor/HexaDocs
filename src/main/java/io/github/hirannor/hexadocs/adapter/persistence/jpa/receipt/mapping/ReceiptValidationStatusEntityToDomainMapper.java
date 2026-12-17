package io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.mapping;

import io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.ReceiptValidationStatusEntity;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptValidationStatus;

import java.util.function.Function;

public class ReceiptValidationStatusEntityToDomainMapper
        implements Function<ReceiptValidationStatusEntity, ReceiptValidationStatus> {

    @Override
    public ReceiptValidationStatus apply(final ReceiptValidationStatusEntity entity) {
        if (entity == null) return null;

        return switch (entity) {
            case PENDING -> ReceiptValidationStatus.PENDING;
            case VALID -> ReceiptValidationStatus.VALID;
            case NEEDS_REVIEW -> ReceiptValidationStatus.NEEDS_REVIEW;
        };
    }
}
