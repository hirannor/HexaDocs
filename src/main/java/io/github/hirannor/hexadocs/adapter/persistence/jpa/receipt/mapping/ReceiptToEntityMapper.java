package io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.mapping;

import io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.ReceiptDuplicateStatusEntity;
import io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.ReceiptEntity;
import io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.ReceiptValidationStatusEntity;
import io.github.hirannor.hexadocs.domain.receipt.Receipt;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptDuplicateStatus;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptId;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptValidationStatus;

import java.time.Instant;
import java.util.Currency;
import java.util.Optional;
import java.util.function.Function;

public class ReceiptToEntityMapper implements Function<Receipt, ReceiptEntity> {

    private final Function<ReceiptValidationStatus, ReceiptValidationStatusEntity> mapStatus;
    private final Function<ReceiptDuplicateStatus, ReceiptDuplicateStatusEntity> mapDuplicateStatus;

    public ReceiptToEntityMapper() {
        this.mapStatus = new ReceiptValidationStatusToEntityMapper();
        this.mapDuplicateStatus = new ReceiptDuplicateStatusToEntityMapper();
    }

    @Override
    public ReceiptEntity apply(final Receipt receipt) {
        if (receipt == null) return null;

        final ReceiptEntity entity = new ReceiptEntity();

        entity.setReceiptId(receipt.id().asText());
        entity.setDocumentId(receipt.documentId().asText());
        entity.setKnowledgeBaseId(receipt.knowledgeBaseId().asText());
        entity.setContentFingerprint(receipt.contentFingerprint().value());
        entity.setMerchantName(receipt.merchantName());
        entity.setPurchaseDate(receipt.purchaseDate());
        entity.setPurchaseTime(receipt.purchaseTime());
        entity.setCurrencyCode(Optional.ofNullable(receipt.currency()).map(Currency::getCurrencyCode).orElse(null));
        entity.setTotalAmount(receipt.total());
        entity.setValidationStatus(mapStatus.apply(receipt.validationStatus()));
        entity.setDuplicateStatus(mapDuplicateStatus.apply(receipt.duplicateStatus()));
        entity.setDuplicateOfReceiptId(Optional.ofNullable(receipt.duplicateOf()).map(ReceiptId::asText)
                .orElse(null));
        entity.setReviewedAt(receipt.reviewedAt());
        entity.setCreatedAt(Instant.now());

        return entity;
    }
}
