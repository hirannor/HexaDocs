package io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt;

import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;
import io.github.hirannor.hexadocs.domain.product.NormalizedProduct;
import io.github.hirannor.hexadocs.domain.product.ProductCategoryCode;
import io.github.hirannor.hexadocs.domain.receipt.ContentFingerprint;
import io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.mapping.ReceiptToEntityMapper;
import io.github.hirannor.hexadocs.domain.receipt.CorrectReceipt;
import io.github.hirannor.hexadocs.domain.receipt.CreateReceipt;
import io.github.hirannor.hexadocs.domain.receipt.Receipt;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptAdjustment;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptDuplicateDetector;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptDuplicateStatus;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptFilter;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptId;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptNotFound;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptLineItem;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptTax;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptValidationStatus;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptValidator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.Currency;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class JpaReceiptRepositoryTest {

    private static final ContentFingerprint FINGERPRINT = ContentFingerprint.of(new byte[]{1, 2, 3});

    private final DocumentId documentId = DocumentId.generate();
    private final KnowledgeBaseId knowledgeBaseId = KnowledgeBaseId.generate();

    private ReceiptSpringDataJpaRepository receipts;
    private ReceiptLineItemSpringDataJpaRepository lineItems;
    private ReceiptAdjustmentSpringDataJpaRepository adjustments;
    private ReceiptTaxSpringDataJpaRepository taxes;
    private ReceiptValidationFindingSpringDataJpaRepository validationFindings;
    private JpaReceiptRepository repository;

    @BeforeEach
    void setUp() {
        receipts = mock(ReceiptSpringDataJpaRepository.class);
        lineItems = mock(ReceiptLineItemSpringDataJpaRepository.class);
        adjustments = mock(ReceiptAdjustmentSpringDataJpaRepository.class);
        taxes = mock(ReceiptTaxSpringDataJpaRepository.class);
        validationFindings = mock(ReceiptValidationFindingSpringDataJpaRepository.class);
        repository = new JpaReceiptRepository(receipts, lineItems, adjustments, taxes, validationFindings);
    }

    @Test
    @SuppressWarnings("unchecked")
    void saveWritesTheValidationStatusAndTheNumberedFindings() {
        final Receipt receipt = needsReviewReceipt();

        repository.save(receipt);

        final ArgumentCaptor<ReceiptEntity> header = ArgumentCaptor.forClass(ReceiptEntity.class);
        verify(receipts).saveAndFlush(header.capture());
        assertThat(header.getValue().getValidationStatus()).isEqualTo(ReceiptValidationStatusEntity.NEEDS_REVIEW);

        final ArgumentCaptor<Iterable<ReceiptValidationFindingEntity>> saved = ArgumentCaptor.forClass(Iterable.class);
        verify(validationFindings).saveAll(saved.capture());
        assertThat(saved.getValue()).extracting(ReceiptValidationFindingEntity::getFindingNumber,
                        ReceiptValidationFindingEntity::getCode, ReceiptValidationFindingEntity::getLineNumber)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(1, ReceiptValidationCodeEntity.MISSING_MERCHANT, null),
                        org.assertj.core.groups.Tuple.tuple(2, ReceiptValidationCodeEntity.LINE_TOTAL_MISMATCH, 1));
        assertThat(saved.getValue()).allSatisfy(finding -> {
            assertThat(finding.getReceiptId()).isEqualTo(receipt.id().asText());
            assertThat(finding.getMessage()).isNotBlank();
        });
    }

    @Test
    void saveOfAValidReceiptWritesNoFindings() {
        repository.save(validReceipt());

        final ArgumentCaptor<ReceiptEntity> header = ArgumentCaptor.forClass(ReceiptEntity.class);
        verify(receipts).saveAndFlush(header.capture());
        assertThat(header.getValue().getValidationStatus()).isEqualTo(ReceiptValidationStatusEntity.VALID);
        verify(validationFindings).saveAll(List.of());
    }

    @Test
    void findByDocumentIdMapsTheValidationStatusAndFindingsBack() {
        final Receipt original = needsReviewReceipt();
        final String receiptId = original.id().asText();
        when(receipts.findByDocumentId(documentId.asText())).thenReturn(Optional.of(
                new io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.mapping.ReceiptToEntityMapper()
                        .apply(original)));
        when(validationFindings.findAllByReceiptIdOrderByFindingNumberAsc(receiptId)).thenReturn(
                new io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.mapping
                        .ReceiptToValidationFindingEntitiesMapper().apply(original));

        final Receipt loaded = repository.findByDocumentId(documentId).orElseThrow();

        assertThat(loaded.validationStatus()).isEqualTo(ReceiptValidationStatus.NEEDS_REVIEW);
        assertThat(loaded.validationFindings()).isEqualTo(original.validationFindings());
    }

    @Test
    void findByDocumentIdKeepsAPendingReceiptPending() {
        final Receipt pending = receipt();
        when(receipts.findByDocumentId(documentId.asText())).thenReturn(Optional.of(
                new io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.mapping.ReceiptToEntityMapper()
                        .apply(pending)));

        final Receipt loaded = repository.findByDocumentId(documentId).orElseThrow();

        assertThat(loaded.validationStatus()).isEqualTo(ReceiptValidationStatus.PENDING);
        assertThat(loaded.validationFindings()).isEmpty();
    }

    private Receipt validReceipt() {
        final Receipt receipt = Receipt.create(CreateReceipt.issue(documentId, knowledgeBaseId, FINGERPRINT,
                "SHOP LTD",
                LocalDate.of(2026, 12, 17), null, Currency.getInstance("EUR"),
                List.of(ReceiptLineItem.of("MILK", null, null, null, new BigDecimal("2.50"))), List.of(), List.of(),
                new BigDecimal("2.50")));
        receipt.validate(validator());

        return receipt;
    }

    /**
     * No merchant, and a line total (2 x 1.00 = 2.00) that disagrees with the printed 2.50.
     */
    private Receipt needsReviewReceipt() {
        final Receipt receipt = Receipt.create(CreateReceipt.issue(documentId, knowledgeBaseId, FINGERPRINT,
                null,
                LocalDate.of(2026, 12, 17), null, Currency.getInstance("EUR"),
                List.of(ReceiptLineItem.of("MILK", new BigDecimal("2"), new BigDecimal("1.00"), null,
                        new BigDecimal("2.50"))), List.of(), List.of(), new BigDecimal("2.50")));
        receipt.validate(validator());

        return receipt;
    }

    private static ReceiptValidator validator() {
        return new ReceiptValidator(new BigDecimal("0.01"),
                Clock.fixed(Instant.parse("2026-12-17T12:00:00Z"), ZoneOffset.UTC));
    }

    @Test
    @SuppressWarnings("unchecked")
    void saveWritesTheFlushedHeaderBeforeTheNumberedChildRows() {
        final Receipt receipt = receipt();

        repository.save(receipt);

        final InOrder order = inOrder(receipts, lineItems, adjustments, taxes);
        order.verify(receipts).saveAndFlush(any());
        order.verify(lineItems).saveAll(any());

        final ArgumentCaptor<ReceiptEntity> header = ArgumentCaptor.forClass(ReceiptEntity.class);
        verify(receipts).saveAndFlush(header.capture());
        assertThat(header.getValue().getReceiptId()).isEqualTo(receipt.id().asText());
        assertThat(header.getValue().getDocumentId()).isEqualTo(documentId.asText());
        assertThat(header.getValue().getKnowledgeBaseId()).isEqualTo(knowledgeBaseId.asText());
        assertThat(header.getValue().getMerchantName()).isEqualTo("SHOP LTD");
        assertThat(header.getValue().getPurchaseDate()).isEqualTo(LocalDate.of(2026, 12, 17));
        assertThat(header.getValue().getPurchaseTime()).isEqualTo(LocalTime.of(10, 52, 41));
        assertThat(header.getValue().getCurrencyCode()).isEqualTo("HUF");
        assertThat(header.getValue().getTotalAmount()).isEqualTo(new BigDecimal("1150"));
        assertThat(header.getValue().getCreatedAt()).isNotNull();

        final ArgumentCaptor<Iterable<ReceiptLineItemEntity>> items = ArgumentCaptor.forClass(Iterable.class);
        verify(lineItems).saveAll(items.capture());
        assertThat(items.getValue()).extracting(ReceiptLineItemEntity::getLineNumber,
                        ReceiptLineItemEntity::getDescription, ReceiptLineItemEntity::getQuantity,
                        ReceiptLineItemEntity::getDiscountAmount, ReceiptLineItemEntity::getLineTotal)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(1, "MILK", new BigDecimal("2"), null,
                                new BigDecimal("700")),
                        org.assertj.core.groups.Tuple.tuple(2, "BREAD", null, new BigDecimal("-100"),
                                new BigDecimal("500")));
        assertThat(items.getValue()).allSatisfy(item ->
                assertThat(item.getReceiptId()).isEqualTo(receipt.id().asText()));

        final ArgumentCaptor<Iterable<ReceiptAdjustmentEntity>> savedAdjustments =
                ArgumentCaptor.forClass(Iterable.class);
        verify(adjustments).saveAll(savedAdjustments.capture());
        assertThat(savedAdjustments.getValue()).extracting(ReceiptAdjustmentEntity::getLineNumber,
                ReceiptAdjustmentEntity::getAmount).containsExactly(
                org.assertj.core.groups.Tuple.tuple(1, new BigDecimal("-50")));

        final ArgumentCaptor<Iterable<ReceiptTaxEntity>> savedTaxes = ArgumentCaptor.forClass(Iterable.class);
        verify(taxes).saveAll(savedTaxes.capture());
        assertThat(savedTaxes.getValue()).extracting(ReceiptTaxEntity::getLabel, ReceiptTaxEntity::getRate,
                ReceiptTaxEntity::getAmount).containsExactly(
                org.assertj.core.groups.Tuple.tuple("A", new BigDecimal("27"), new BigDecimal("244")));
    }

    @Test
    void findByDocumentIdMapsTheRowsBackInLineOrder() {
        final Receipt original = receipt();
        final String receiptId = original.id().asText();
        final ReceiptEntity header = new io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.mapping
                .ReceiptToEntityMapper().apply(original);
        when(receipts.findByDocumentId(documentId.asText())).thenReturn(Optional.of(header));
        when(lineItems.findAllByReceiptIdOrderByLineNumberAsc(receiptId)).thenReturn(
                new io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.mapping
                        .ReceiptToLineItemEntitiesMapper().apply(original));
        when(adjustments.findAllByReceiptIdOrderByLineNumberAsc(receiptId)).thenReturn(
                new io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.mapping
                        .ReceiptToAdjustmentEntitiesMapper().apply(original));
        when(taxes.findAllByReceiptIdOrderByLineNumberAsc(receiptId)).thenReturn(
                new io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.mapping
                        .ReceiptToTaxEntitiesMapper().apply(original));

        final Receipt loaded = repository.findByDocumentId(documentId).orElseThrow();

        assertThat(loaded.id()).isEqualTo(original.id());
        assertThat(loaded.documentId()).isEqualTo(documentId);
        assertThat(loaded.knowledgeBaseId()).isEqualTo(knowledgeBaseId);
        assertThat(loaded.merchantName()).isEqualTo(original.merchantName());
        assertThat(loaded.purchaseDate()).isEqualTo(original.purchaseDate());
        assertThat(loaded.purchaseTime()).isEqualTo(original.purchaseTime());
        assertThat(loaded.currency()).isEqualTo(original.currency());
        assertThat(loaded.lineItems()).isEqualTo(original.lineItems());
        assertThat(loaded.adjustments()).isEqualTo(original.adjustments());
        assertThat(loaded.taxes()).isEqualTo(original.taxes());
        assertThat(loaded.total()).isEqualTo(original.total());
    }

    @Test
    @SuppressWarnings("unchecked")
    void normalizedProductsAreWrittenWithTheLineItemsAndMappedBack() {
        final Receipt original = receipt();
        original.normalizeProducts(item -> item.description().equals("MILK")
                ? NormalizedProduct.of("Milk", ProductCategoryCode.of("FOOD"))
                : NormalizedProduct.of("Bread", ProductCategoryCode.of("FOOD")));

        repository.save(original);

        final ArgumentCaptor<Iterable<ReceiptLineItemEntity>> items = ArgumentCaptor.forClass(Iterable.class);
        verify(lineItems).saveAll(items.capture());
        assertThat(items.getValue()).extracting(ReceiptLineItemEntity::getDescription,
                        ReceiptLineItemEntity::getProductName, ReceiptLineItemEntity::getCategoryCode)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("MILK", "Milk", "FOOD"),
                        org.assertj.core.groups.Tuple.tuple("BREAD", "Bread", "FOOD"));

        arrangeStored(original, (List<ReceiptLineItemEntity>) items.getValue());

        assertThat(repository.findByDocumentId(documentId).orElseThrow().lineItems())
                .isEqualTo(original.lineItems());
    }

    @Test
    void lineItemsStoredWithoutAProductAreReadAsNotNormalized() {
        final Receipt original = receipt();
        arrangeStored(original, new io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.mapping
                .ReceiptToLineItemEntitiesMapper().apply(original));

        assertThat(repository.findByDocumentId(documentId).orElseThrow().lineItems())
                .noneMatch(ReceiptLineItem::normalized);
    }

    private void arrangeStored(final Receipt receipt, final List<ReceiptLineItemEntity> items) {
        when(receipts.findByDocumentId(documentId.asText())).thenReturn(Optional.of(
                new io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.mapping.ReceiptToEntityMapper()
                        .apply(receipt)));
        when(lineItems.findAllByReceiptIdOrderByLineNumberAsc(receipt.id().asText())).thenReturn(items);
    }

    @Test
    void missingCurrencyIsStoredAsNull() {
        final Receipt receipt = Receipt.create(CreateReceipt.issue(documentId, knowledgeBaseId, FINGERPRINT,
                null, null, null,
                null, List.of(), List.of(), List.of(), new BigDecimal("100.00")));

        repository.save(receipt);

        final ArgumentCaptor<ReceiptEntity> header = ArgumentCaptor.forClass(ReceiptEntity.class);
        verify(receipts).saveAndFlush(header.capture());
        assertThat(header.getValue().getCurrencyCode()).isNull();
    }

    @Test
    void saveWritesTheFingerprintAndTheDuplicateStatusWithItsOriginal() {
        final Receipt original = receiptOf(DocumentId.generate());
        final Receipt copy = receipt();
        copy.checkDuplicates(new ReceiptDuplicateDetector(), List.of(original));

        repository.save(copy);

        final ArgumentCaptor<ReceiptEntity> header = ArgumentCaptor.forClass(ReceiptEntity.class);
        verify(receipts).saveAndFlush(header.capture());
        assertThat(header.getValue().getContentFingerprint()).isEqualTo(FINGERPRINT.value());
        assertThat(header.getValue().getDuplicateStatus()).isEqualTo(ReceiptDuplicateStatusEntity.CONFIRMED);
        assertThat(header.getValue().getDuplicateOfReceiptId()).isEqualTo(original.id().asText());
    }

    @Test
    void saveOfAPendingReceiptWritesNoOriginal() {
        repository.save(receipt());

        final ArgumentCaptor<ReceiptEntity> header = ArgumentCaptor.forClass(ReceiptEntity.class);
        verify(receipts).saveAndFlush(header.capture());
        assertThat(header.getValue().getDuplicateStatus()).isEqualTo(ReceiptDuplicateStatusEntity.PENDING);
        assertThat(header.getValue().getDuplicateOfReceiptId()).isNull();
    }

    @Test
    void findDuplicateCandidatesSearchesByFingerprintOrPurchaseDateAndKeepsTheStoredOrder() {
        final Receipt first = receiptOf(DocumentId.generate());
        final Receipt second = receipt();
        second.checkDuplicates(new ReceiptDuplicateDetector(), List.of(first));
        final LocalDate day = LocalDate.of(2026, 12, 17);
        when(receipts.findAllByKnowledgeBaseIdAndContentFingerprintOrPurchaseDate(knowledgeBaseId.asText(),
                FINGERPRINT.value(), day)).thenReturn(List.of(
                new io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.mapping.ReceiptToEntityMapper()
                        .apply(first),
                new io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.mapping.ReceiptToEntityMapper()
                        .apply(second)));

        final List<Receipt> candidates = repository.findDuplicateCandidates(knowledgeBaseId, FINGERPRINT, day);

        assertThat(candidates).extracting(Receipt::id).containsExactly(first.id(), second.id());
        assertThat(candidates.get(0).contentFingerprint()).isEqualTo(FINGERPRINT);
        assertThat(candidates.get(1).duplicateStatus()).isEqualTo(ReceiptDuplicateStatus.CONFIRMED);
        assertThat(candidates.get(1).duplicateOf()).isEqualTo(first.id());
    }

    @Test
    void findDuplicateCandidatesWithoutAPurchaseDateSearchesByFingerprintOnly() {
        when(receipts.findAllByKnowledgeBaseIdAndContentFingerprintOrderByCreatedAtAscIdAsc(knowledgeBaseId.asText(),
                FINGERPRINT.value())).thenReturn(List.of(
                new io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.mapping.ReceiptToEntityMapper()
                        .apply(receipt())));

        assertThat(repository.findDuplicateCandidates(knowledgeBaseId, FINGERPRINT, null)).hasSize(1);
        verify(receipts, never()).findAllByKnowledgeBaseIdAndContentFingerprintOrPurchaseDate(any(), any(), any());
    }

    @Test
    void updateChangesTheHeaderRowAndReplacesLineItemsAndFindingsAfterDeletingTheOldOnes() {
        final Receipt receipt = validReceipt();
        final ReceiptEntity stored = new ReceiptToEntityMapper().apply(receipt);
        when(receipts.findForUpdateByReceiptId(receipt.id().asText())).thenReturn(Optional.of(stored));
        final Instant reviewedAt = Instant.parse("2026-12-18T09:00:00Z");

        receipt.correct(CorrectReceipt.issue("CORNER SHOP", LocalDate.of(2026, 12, 16), null,
                Currency.getInstance("EUR"), List.of(ReceiptLineItem.of("TEA", null, null, null, new BigDecimal("3.00"))),
                new BigDecimal("3.00")), validator(), reviewedAt);
        repository.update(receipt);

        assertThat(stored.getMerchantName()).isEqualTo("CORNER SHOP");
        assertThat(stored.getPurchaseDate()).isEqualTo(LocalDate.of(2026, 12, 16));
        assertThat(stored.getPurchaseTime()).isNull();
        assertThat(stored.getCurrencyCode()).isEqualTo("EUR");
        assertThat(stored.getTotalAmount()).isEqualTo(new BigDecimal("3.00"));
        assertThat(stored.getValidationStatus()).isEqualTo(ReceiptValidationStatusEntity.VALID);
        assertThat(stored.getReviewedAt()).isEqualTo(reviewedAt);
        assertThat(stored.getReceiptId()).isEqualTo(receipt.id().asText());
        assertThat(stored.getContentFingerprint()).isEqualTo(FINGERPRINT.value());

        final InOrder inOrder = inOrder(lineItems, validationFindings);
        inOrder.verify(lineItems).deleteAllByReceiptId(receipt.id().asText());
        inOrder.verify(lineItems).saveAll(org.mockito.ArgumentMatchers.<Iterable<ReceiptLineItemEntity>>argThat(
                rows -> java.util.stream.StreamSupport.stream(rows.spliterator(), false)
                        .map(ReceiptLineItemEntity::getDescription).toList().equals(List.of("TEA"))));
        verify(validationFindings).deleteAllByReceiptId(receipt.id().asText());
        verify(validationFindings).saveAll(List.of());
        verify(adjustments, never()).saveAll(any());
        verify(taxes, never()).saveAll(any());
    }

    @Test
    void updateStoresADuplicateDecisionOnTheHeaderRow() {
        final Receipt original = receiptOf(DocumentId.generate());
        final Receipt receipt = receipt();
        receipt.checkDuplicates(new ReceiptDuplicateDetector(), List.of());
        final ReceiptEntity stored = new ReceiptToEntityMapper().apply(receipt);
        when(receipts.findForUpdateByReceiptId(receipt.id().asText())).thenReturn(Optional.of(stored));
        final Receipt suspected = Receipt.empty().id(receipt.id()).documentId(documentId)
                .knowledgeBaseId(knowledgeBaseId).contentFingerprint(FINGERPRINT).total(BigDecimal.TEN)
                .duplicateStatus(ReceiptDuplicateStatus.SUSPECTED).duplicateOf(original.id()).create();

        suspected.confirmDuplicate(Instant.parse("2026-12-18T09:00:00Z"));
        repository.update(suspected);

        assertThat(stored.getDuplicateStatus()).isEqualTo(ReceiptDuplicateStatusEntity.CONFIRMED);
        assertThat(stored.getDuplicateOfReceiptId()).isEqualTo(original.id().asText());

    }

    @Test
    void updateOfAReceiptThatWasNeverStoredFailsWithoutTouchingTheChildRows() {
        final Receipt receipt = receipt();
        when(receipts.findForUpdateByReceiptId(receipt.id().asText())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> repository.update(receipt)).isInstanceOf(ReceiptNotFound.class);

        verify(lineItems, never()).deleteAllByReceiptId(any());
        verify(lineItems, never()).saveAll(any());
    }

    @Test
    void findByIdAndFindByIdForUpdateLoadTheReceiptWithItsReviewTime() {
        final Receipt receipt = receipt();
        final Instant reviewedAt = Instant.parse("2026-12-18T09:00:00Z");
        final ReceiptEntity entity = new ReceiptToEntityMapper().apply(receipt);
        entity.setReviewedAt(reviewedAt);
        when(receipts.findByReceiptId(receipt.id().asText())).thenReturn(Optional.of(entity));
        when(receipts.findForUpdateByReceiptId(receipt.id().asText())).thenReturn(Optional.of(entity));

        assertThat(repository.findById(receipt.id())).map(Receipt::reviewedAt).contains(reviewedAt);
        assertThat(repository.findByIdForUpdate(receipt.id())).map(Receipt::id).contains(receipt.id());
        assertThat(repository.findById(ReceiptId.generate())).isEmpty();
    }

    @Test
    void findAllWithoutCriteriaMatchesEveryStatusInEveryKnowledgeBase() {
        final Receipt receipt = receipt();
        when(receipts.findAllByStatuses(any(), any())).thenReturn(List.of(new ReceiptToEntityMapper().apply(receipt)));

        final List<Receipt> found = repository.findAll(ReceiptFilter.of(null, null, null));

        assertThat(found).extracting(Receipt::id).containsExactly(receipt.id());
        verify(receipts).findAllByStatuses(List.of(ReceiptValidationStatusEntity.values()),
                List.of(ReceiptDuplicateStatusEntity.values()));
        verify(receipts, never()).findAllByKnowledgeBaseIdAndStatuses(any(), any(), any());
    }

    @Test
    void findAllWithCriteriaMatchesOnlyThoseStatusesInTheKnowledgeBase() {
        repository.findAll(ReceiptFilter.of(knowledgeBaseId, ReceiptValidationStatus.NEEDS_REVIEW,
                ReceiptDuplicateStatus.SUSPECTED));

        verify(receipts).findAllByKnowledgeBaseIdAndStatuses(knowledgeBaseId.asText(),
                List.of(ReceiptValidationStatusEntity.NEEDS_REVIEW), List.of(ReceiptDuplicateStatusEntity.SUSPECTED));
        verify(receipts, never()).findAllByStatuses(any(), any());
    }

    private Receipt receipt() {
        return receiptOf(documentId);
    }

    private Receipt receiptOf(final DocumentId document) {
        return Receipt.create(CreateReceipt.issue(document, knowledgeBaseId, FINGERPRINT, "SHOP LTD",
                LocalDate.of(2026, 12, 17), LocalTime.of(10, 52, 41), Currency.getInstance("HUF"),
                List.of(ReceiptLineItem.of("MILK", new BigDecimal("2"), new BigDecimal("350"), null,
                                new BigDecimal("700")),
                        ReceiptLineItem.of("BREAD", null, null, new BigDecimal("-100"), new BigDecimal("500"))),
                List.of(ReceiptAdjustment.of("COUPON", new BigDecimal("-50"))),
                List.of(ReceiptTax.of("A", new BigDecimal("27"), new BigDecimal("244"))),
                new BigDecimal("1150")));
    }
}
