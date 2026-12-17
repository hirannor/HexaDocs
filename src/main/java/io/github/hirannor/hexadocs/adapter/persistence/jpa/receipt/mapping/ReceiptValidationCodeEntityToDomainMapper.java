package io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.mapping;

import io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.ReceiptValidationCodeEntity;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptValidationCode;

import java.util.function.Function;

public class ReceiptValidationCodeEntityToDomainMapper
        implements Function<ReceiptValidationCodeEntity, ReceiptValidationCode> {

    @Override
    public ReceiptValidationCode apply(final ReceiptValidationCodeEntity entity) {
        if (entity == null) return null;

        return switch (entity) {
            case MISSING_MERCHANT -> ReceiptValidationCode.MISSING_MERCHANT;
            case MISSING_PURCHASE_DATE -> ReceiptValidationCode.MISSING_PURCHASE_DATE;
            case MISSING_CURRENCY -> ReceiptValidationCode.MISSING_CURRENCY;
            case MISSING_TOTAL -> ReceiptValidationCode.MISSING_TOTAL;
            case PURCHASE_DATE_IN_FUTURE -> ReceiptValidationCode.PURCHASE_DATE_IN_FUTURE;
            case LINE_TOTAL_MISSING -> ReceiptValidationCode.LINE_TOTAL_MISSING;
            case LINE_TOTAL_MISMATCH -> ReceiptValidationCode.LINE_TOTAL_MISMATCH;
            case TOTAL_MISMATCH -> ReceiptValidationCode.TOTAL_MISMATCH;
        };
    }
}
