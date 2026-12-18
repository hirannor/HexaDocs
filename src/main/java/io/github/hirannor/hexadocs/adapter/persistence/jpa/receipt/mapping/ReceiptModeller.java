package io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.mapping;

import io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.ReceiptDuplicateStatusEntity;
import io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.ReceiptEntity;
import io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.ReceiptValidationStatusEntity;
import io.github.hirannor.hexadocs.domain.receipt.Receipt;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptDuplicateStatus;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptId;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptValidationStatus;

import java.util.Currency;
import java.util.Optional;
import java.util.function.Function;

/**
 * Applies the values a review can change to a stored receipt row. Identity, document, knowledge base, file fingerprint
 * and creation time stay as stored.
 */
public class ReceiptModeller {

    private final Receipt domain;
    private final Function<ReceiptValidationStatus, ReceiptValidationStatusEntity> mapStatus;
    private final Function<ReceiptDuplicateStatus, ReceiptDuplicateStatusEntity> mapDuplicateStatus;

    private ReceiptModeller(final Receipt domain) {
        this.domain = domain;
        this.mapStatus = new ReceiptValidationStatusToEntityMapper();
        this.mapDuplicateStatus = new ReceiptDuplicateStatusToEntityMapper();
    }

    public static ReceiptModeller applyChangesFrom(final Receipt domain) {
        return new ReceiptModeller(domain);
    }

    public ReceiptEntity to(final ReceiptEntity entity) {
        if (entity == null) return null;

        entity.setMerchantName(domain.merchantName());
        entity.setPurchaseDate(domain.purchaseDate());
        entity.setPurchaseTime(domain.purchaseTime());
        entity.setCurrencyCode(Optional.ofNullable(domain.currency()).map(Currency::getCurrencyCode).orElse(null));
        entity.setTotalAmount(domain.total());
        entity.setValidationStatus(mapStatus.apply(domain.validationStatus()));
        entity.setDuplicateStatus(mapDuplicateStatus.apply(domain.duplicateStatus()));
        entity.setDuplicateOfReceiptId(Optional.ofNullable(domain.duplicateOf()).map(ReceiptId::asText).orElse(null));
        entity.setReviewedAt(domain.reviewedAt());

        return entity;
    }
}
