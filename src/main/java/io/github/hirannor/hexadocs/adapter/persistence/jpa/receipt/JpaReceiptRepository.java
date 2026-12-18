package io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt;

import io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.mapping.ReceiptDuplicateStatusToEntityMapper;
import io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.mapping.ReceiptModeller;
import io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.mapping.ReceiptRowsToDomainMapper;
import io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.mapping.ReceiptToAdjustmentEntitiesMapper;
import io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.mapping.ReceiptToEntityMapper;
import io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.mapping.ReceiptToLineItemEntitiesMapper;
import io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.mapping.ReceiptToTaxEntitiesMapper;
import io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.mapping.ReceiptToValidationFindingEntitiesMapper;
import io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.mapping.ReceiptValidationStatusToEntityMapper;
import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;
import io.github.hirannor.hexadocs.domain.receipt.ContentFingerprint;
import io.github.hirannor.hexadocs.domain.receipt.Receipt;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptDuplicateStatus;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptFilter;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptId;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptNotFound;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptRepository;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptValidationStatus;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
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
    private final Function<ReceiptValidationStatus, ReceiptValidationStatusEntity> mapValidationStatus;
    private final Function<ReceiptDuplicateStatus, ReceiptDuplicateStatusEntity> mapDuplicateStatus;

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
        this.mapValidationStatus = new ReceiptValidationStatusToEntityMapper();
        this.mapDuplicateStatus = new ReceiptDuplicateStatusToEntityMapper();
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
        return receipts.findByDocumentId(documentId.asText()).map(this::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Receipt> findById(final ReceiptId receiptId) {
        return receipts.findByReceiptId(receiptId.asText()).map(this::toDomain);
    }

    @Override
    public Optional<Receipt> findByIdForUpdate(final ReceiptId receiptId) {
        return receipts.findForUpdateByReceiptId(receiptId.asText()).map(this::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Receipt> findAll(final ReceiptFilter filter) {
        final List<ReceiptValidationStatusEntity> validationStatuses = filter.validationStatus() == null
                ? List.of(ReceiptValidationStatusEntity.values())
                : List.of(mapValidationStatus.apply(filter.validationStatus()));
        final List<ReceiptDuplicateStatusEntity> duplicateStatuses = filter.duplicateStatus() == null
                ? List.of(ReceiptDuplicateStatusEntity.values())
                : List.of(mapDuplicateStatus.apply(filter.duplicateStatus()));

        final List<ReceiptEntity> found = filter.knowledgeBaseId() == null
                ? receipts.findAllByStatuses(validationStatuses, duplicateStatuses)
                : receipts.findAllByKnowledgeBaseIdAndStatuses(filter.knowledgeBaseId().asText(), validationStatuses,
                duplicateStatuses);

        return found.stream().map(this::toDomain).toList();
    }

    /**
     * Updates the header row by dirty checking, then replaces the line item and validation finding rows: the old ones
     * are deleted before the new ones are inserted, because their line and finding numbers are unique per receipt.
     * The receipt row is locked first, so the update does not interleave with another review.
     */
    @Override
    public void update(final Receipt receipt) {
        final ReceiptEntity entity = receipts.findForUpdateByReceiptId(receipt.id().asText())
                .orElseThrow(() -> new ReceiptNotFound("Receipt not found: " + receipt.id().asText()));

        ReceiptModeller.applyChangesFrom(receipt).to(entity);

        final String receiptId = receipt.id().asText();

        lineItems.deleteAllByReceiptId(receiptId);
        validationFindings.deleteAllByReceiptId(receiptId);

        lineItems.saveAll(mapToLineItemEntities.apply(receipt));
        validationFindings.saveAll(mapToValidationFindingEntities.apply(receipt));
    }

    /**
     * Without a purchase date the fingerprint alone selects, so no {@code NULL} parameter reaches the query.
     */
    @Override
    @Transactional(readOnly = true)
    public List<Receipt> findDuplicateCandidates(final KnowledgeBaseId knowledgeBaseId,
                                                 final ContentFingerprint contentFingerprint,
                                                 final LocalDate purchaseDate) {
        final List<ReceiptEntity> candidates = purchaseDate == null
                ? receipts.findAllByKnowledgeBaseIdAndContentFingerprintOrderByCreatedAtAscIdAsc(
                knowledgeBaseId.asText(), contentFingerprint.value())
                : receipts.findAllByKnowledgeBaseIdAndContentFingerprintOrPurchaseDate(knowledgeBaseId.asText(),
                contentFingerprint.value(), purchaseDate);

        return candidates.stream().map(this::toDomain).toList();
    }

    private Receipt toDomain(final ReceiptEntity entity) {
        final String receiptId = entity.getReceiptId();

        return mapToDomain.apply(new ReceiptRows(entity,
                lineItems.findAllByReceiptIdOrderByLineNumberAsc(receiptId),
                adjustments.findAllByReceiptIdOrderByLineNumberAsc(receiptId),
                taxes.findAllByReceiptIdOrderByLineNumberAsc(receiptId),
                validationFindings.findAllByReceiptIdOrderByFindingNumberAsc(receiptId)));
    }
}
