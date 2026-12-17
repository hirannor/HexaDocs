package io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.mapping;

import io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.ReceiptValidationCodeEntity;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptValidationCode;

import java.util.function.Function;

public class ReceiptValidationCodeToEntityMapper
        implements Function<ReceiptValidationCode, ReceiptValidationCodeEntity> {

    @Override
    public ReceiptValidationCodeEntity apply(final ReceiptValidationCode domain) {
        if (domain == null) return null;

        return switch (domain) {
            case MISSING_MERCHANT -> ReceiptValidationCodeEntity.MISSING_MERCHANT;
            case MISSING_PURCHASE_DATE -> ReceiptValidationCodeEntity.MISSING_PURCHASE_DATE;
            case MISSING_CURRENCY -> ReceiptValidationCodeEntity.MISSING_CURRENCY;
            case MISSING_TOTAL -> ReceiptValidationCodeEntity.MISSING_TOTAL;
            case PURCHASE_DATE_IN_FUTURE -> ReceiptValidationCodeEntity.PURCHASE_DATE_IN_FUTURE;
            case LINE_TOTAL_MISSING -> ReceiptValidationCodeEntity.LINE_TOTAL_MISSING;
            case LINE_TOTAL_MISMATCH -> ReceiptValidationCodeEntity.LINE_TOTAL_MISMATCH;
            case TOTAL_MISMATCH -> ReceiptValidationCodeEntity.TOTAL_MISMATCH;
        };
    }
}
