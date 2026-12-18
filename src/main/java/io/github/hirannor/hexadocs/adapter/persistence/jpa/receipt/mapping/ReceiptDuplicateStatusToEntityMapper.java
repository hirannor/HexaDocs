package io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.mapping;

import io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.ReceiptDuplicateStatusEntity;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptDuplicateStatus;

import java.util.function.Function;

public class ReceiptDuplicateStatusToEntityMapper
        implements Function<ReceiptDuplicateStatus, ReceiptDuplicateStatusEntity> {

    @Override
    public ReceiptDuplicateStatusEntity apply(final ReceiptDuplicateStatus status) {
        if (status == null) return null;

        return switch (status) {
            case PENDING -> ReceiptDuplicateStatusEntity.PENDING;
            case UNIQUE -> ReceiptDuplicateStatusEntity.UNIQUE;
            case SUSPECTED -> ReceiptDuplicateStatusEntity.SUSPECTED;
            case CONFIRMED -> ReceiptDuplicateStatusEntity.CONFIRMED;
        };
    }
}
