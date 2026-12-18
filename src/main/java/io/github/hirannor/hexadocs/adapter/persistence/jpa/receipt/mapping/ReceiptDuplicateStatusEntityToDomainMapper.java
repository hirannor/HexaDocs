package io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.mapping;

import io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.ReceiptDuplicateStatusEntity;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptDuplicateStatus;

import java.util.function.Function;

public class ReceiptDuplicateStatusEntityToDomainMapper
        implements Function<ReceiptDuplicateStatusEntity, ReceiptDuplicateStatus> {

    @Override
    public ReceiptDuplicateStatus apply(final ReceiptDuplicateStatusEntity entity) {
        if (entity == null) return null;

        return switch (entity) {
            case PENDING -> ReceiptDuplicateStatus.PENDING;
            case UNIQUE -> ReceiptDuplicateStatus.UNIQUE;
            case SUSPECTED -> ReceiptDuplicateStatus.SUSPECTED;
            case CONFIRMED -> ReceiptDuplicateStatus.CONFIRMED;
        };
    }
}
