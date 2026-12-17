package io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt;

import io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.mapping.ReceiptRowsToDomainMapper;
import io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.mapping.ReceiptToAdjustmentEntitiesMapper;
import io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.mapping.ReceiptToEntityMapper;
import io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.mapping.ReceiptToLineItemEntitiesMapper;
import io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.mapping.ReceiptToTaxEntitiesMapper;
import io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.mapping.ReceiptToValidationFindingEntitiesMapper;
import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.receipt.Receipt;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptRepository;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.function.Function;

/**
 * Stores a receipt across its tables, including its validation status and findings. The header row is flushed first,
 * so its unique document constraint fails here, and the child rows' foreign keys find it.
 */
@Repository
@Transactional
class JpaReceiptRepository implements ReceiptRepository {

    private final ReceiptSpringDataJpaRepository receipts;
    private final ReceiptLineItemSpringDataJpaRepository lineItems;
    private final ReceiptAdjustmentSpringDataJpaRepository adjustments;
    private final ReceiptTaxSpringDataJpaRepository taxes;
    private final ReceiptValidationFindingSpringDataJpaRepository validationFindings;
    private final Function<Receipt, ReceiptEntity> mapToEntity;
    private final Function<Receipt, List<ReceiptLineItemEntity>> mapToLineItemEntities;
    private final Function<Receipt, List<ReceiptAdjustmentEntity>> mapToAdjustmentEntities;
    private final Function<Receipt, List<ReceiptTaxEntity>> mapToTaxEntities;
    private final Function<Receipt, List<ReceiptValidationFindingEntity>> mapToValidationFindingEntities;
    private final Function<ReceiptRows, Receipt> mapToDomain;

    JpaReceiptRepository(final ReceiptSpringDataJpaRepository receipts,
                         final ReceiptLineItemSpringDataJpaRepository lineItems,
                         final ReceiptAdjustmentSpringDataJpaRepository adjustments,
                         final ReceiptTaxSpringDataJpaRepository taxes,
                         final ReceiptValidationFindingSpringDataJpaRepository validationFindings) {
        this.receipts = receipts;
        this.lineItems = lineItems;
        this.adjustments = adjustments;
        this.taxes = taxes;
        this.validationFindings = validationFindings;
        this.mapToEntity = new ReceiptToEntityMapper();
        this.mapToLineItemEntities = new ReceiptToLineItemEntitiesMapper();
        this.mapToAdjustmentEntities = new ReceiptToAdjustmentEntitiesMapper();
        this.mapToTaxEntities = new ReceiptToTaxEntitiesMapper();
        this.mapToValidationFindingEntities = new ReceiptToValidationFindingEntitiesMapper();
        this.mapToDomain = new ReceiptRowsToDomainMapper();
    }

    @Override
    public void save(final Receipt receipt) {
        receipts.saveAndFlush(mapToEntity.apply(receipt));

        lineItems.saveAll(mapToLineItemEntities.apply(receipt));
        adjustments.saveAll(mapToAdjustmentEntities.apply(receipt));
        taxes.saveAll(mapToTaxEntities.apply(receipt));
        validationFindings.saveAll(mapToValidationFindingEntities.apply(receipt));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Receipt> findByDocumentId(final DocumentId documentId) {
        return receipts.findByDocumentId(documentId.asText()).map(entity -> {
            final String receiptId = entity.getReceiptId();

            return mapToDomain.apply(new ReceiptRows(entity,
                    lineItems.findAllByReceiptIdOrderByLineNumberAsc(receiptId),
                    adjustments.findAllByReceiptIdOrderByLineNumberAsc(receiptId),
                    taxes.findAllByReceiptIdOrderByLineNumberAsc(receiptId),
                    validationFindings.findAllByReceiptIdOrderByFindingNumberAsc(receiptId)));
        });
    }
}
