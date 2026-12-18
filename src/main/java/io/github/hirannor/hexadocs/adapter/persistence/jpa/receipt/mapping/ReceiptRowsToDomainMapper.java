package io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.mapping;

import io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.ReceiptEntity;
import io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.ReceiptLineItemEntity;
import io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.ReceiptRows;
import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;
import io.github.hirannor.hexadocs.domain.product.NormalizedProduct;
import io.github.hirannor.hexadocs.domain.product.ProductCategoryCode;
import io.github.hirannor.hexadocs.domain.receipt.ContentFingerprint;
import io.github.hirannor.hexadocs.domain.receipt.Receipt;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptAdjustment;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptId;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptLineItem;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptTax;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptValidationFinding;

import java.util.Currency;
import java.util.Optional;
import java.util.function.Function;

public class ReceiptRowsToDomainMapper implements Function<ReceiptRows, Receipt> {

    private final ReceiptValidationStatusEntityToDomainMapper mapStatus;
    private final ReceiptValidationCodeEntityToDomainMapper mapCode;
    private final ReceiptDuplicateStatusEntityToDomainMapper mapDuplicateStatus;

    public ReceiptRowsToDomainMapper() {
        this.mapStatus = new ReceiptValidationStatusEntityToDomainMapper();
        this.mapCode = new ReceiptValidationCodeEntityToDomainMapper();
        this.mapDuplicateStatus = new ReceiptDuplicateStatusEntityToDomainMapper();
    }

    @Override
    public Receipt apply(final ReceiptRows rows) {
        if (rows == null) return null;

        final ReceiptEntity entity = rows.receipt();

        return Receipt.empty().id(ReceiptId.from(entity.getReceiptId()))
                .documentId(DocumentId.from(entity.getDocumentId()))
                .knowledgeBaseId(KnowledgeBaseId.from(entity.getKnowledgeBaseId()))
                .contentFingerprint(ContentFingerprint.from(entity.getContentFingerprint()))
                .merchantName(entity.getMerchantName()).purchaseDate(entity.getPurchaseDate())
                .purchaseTime(entity.getPurchaseTime())
                .currency(Optional.ofNullable(entity.getCurrencyCode()).map(Currency::getInstance).orElse(null))
                .lineItems(rows.lineItems().stream().map(item -> ReceiptLineItem.of(item.getDescription(),
                        item.getQuantity(), item.getUnitPrice(), item.getDiscountAmount(), item.getLineTotal(),
                        productOf(item))).toList())
                .adjustments(rows.adjustments().stream()
                        .map(adjustment -> ReceiptAdjustment.of(adjustment.getDescription(), adjustment.getAmount()))
                        .toList())
                .taxes(rows.taxes().stream().map(tax -> ReceiptTax.of(tax.getLabel(), tax.getRate(), tax.getAmount()))
                        .toList())
                .total(entity.getTotalAmount())
                .validationStatus(mapStatus.apply(entity.getValidationStatus()))
                .validationFindings(rows.validationFindings().stream()
                        .map(finding -> ReceiptValidationFinding.of(mapCode.apply(finding.getCode()),
                                finding.getLineNumber(), finding.getMessage()))
                        .toList())
                .duplicateStatus(mapDuplicateStatus.apply(entity.getDuplicateStatus()))
                .duplicateOf(Optional.ofNullable(entity.getDuplicateOfReceiptId()).map(ReceiptId::from).orElse(null))
                .reviewedAt(entity.getReviewedAt())
                .create();
    }

    /**
     * The item's normalized product, or {@code null} for an item stored without one.
     */
    private static NormalizedProduct productOf(final ReceiptLineItemEntity item) {
        if (item.getProductName() == null && item.getCategoryCode() == null) {
            return null;
        }

        return NormalizedProduct.of(item.getProductName(), ProductCategoryCode.of(item.getCategoryCode()));
    }
}
