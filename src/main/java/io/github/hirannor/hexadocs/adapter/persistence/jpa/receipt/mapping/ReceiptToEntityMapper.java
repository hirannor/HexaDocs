package io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.mapping;

import io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.ReceiptEntity;
import io.github.hirannor.hexadocs.domain.receipt.Receipt;

import java.time.Instant;
import java.util.Currency;
import java.util.Optional;
import java.util.function.Function;

public class ReceiptToEntityMapper implements Function<Receipt, ReceiptEntity> {

    @Override
    public ReceiptEntity apply(final Receipt receipt) {
        if (receipt == null) return null;

        final ReceiptEntity entity = new ReceiptEntity();

        entity.setReceiptId(receipt.id().asText());
        entity.setDocumentId(receipt.documentId().asText());
        entity.setKnowledgeBaseId(receipt.knowledgeBaseId().asText());
        entity.setMerchantName(receipt.merchantName());
        entity.setPurchaseDate(receipt.purchaseDate());
        entity.setPurchaseTime(receipt.purchaseTime());
        entity.setCurrencyCode(Optional.ofNullable(receipt.currency()).map(Currency::getCurrencyCode).orElse(null));
        entity.setTotalAmount(receipt.total());
        entity.setCreatedAt(Instant.now());

        return entity;
    }
}
