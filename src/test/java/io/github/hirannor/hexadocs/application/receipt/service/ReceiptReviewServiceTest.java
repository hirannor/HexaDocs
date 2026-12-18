package io.github.hirannor.hexadocs.application.receipt.service;

import io.github.hirannor.hexadocs.application.receipt.port.normalization.ProductNormalizer;
import io.github.hirannor.hexadocs.application.receipt.service.ReceiptProductResolver.ProductResolution;
import io.github.hirannor.hexadocs.application.receipt.usecase.ChangeLineItemCategory;
import io.github.hirannor.hexadocs.application.receipt.usecase.ResolveReceiptDuplicate;
import io.github.hirannor.hexadocs.application.receipt.usecase.SubmitReceiptCorrection;
import io.github.hirannor.hexadocs.application.receipt.usecase.SubmitReceiptCorrection.CorrectedLineItem;
import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;
import io.github.hirannor.hexadocs.domain.product.CreateProductMapping;
import io.github.hirannor.hexadocs.domain.product.NormalizedProduct;
import io.github.hirannor.hexadocs.domain.product.ProductCategory;
import io.github.hirannor.hexadocs.domain.product.ProductCategoryCode;
import io.github.hirannor.hexadocs.domain.product.ProductCategoryRepository;
import io.github.hirannor.hexadocs.domain.product.ProductMapping;
import io.github.hirannor.hexadocs.domain.product.ProductMappingKey;
import io.github.hirannor.hexadocs.domain.product.ProductMappingRepository;
import io.github.hirannor.hexadocs.domain.receipt.ContentFingerprint;
import io.github.hirannor.hexadocs.domain.receipt.CreateReceipt;
import io.github.hirannor.hexadocs.domain.receipt.Receipt;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptDuplicateDetector;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptDuplicateStatus;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptFilter;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptId;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptLineItem;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptNotFound;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptRepository;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptReviewConflict;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptValidationCode;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptValidationFinding;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptValidationStatus;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptValidator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.Currency;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ReceiptReviewServiceTest {

    private static final ProductCategoryCode FOOD = ProductCategoryCode.of("FOOD");
    private static final ProductCategoryCode HOUSEHOLD = ProductCategoryCode.of("HOUSEHOLD");
    private static final ContentFingerprint FINGERPRINT = ContentFingerprint.of(new byte[]{9, 9});

    private ReceiptRepository receipts;
    private InMemoryProductMappings mappings;
    private ProductCategoryRepository categories;
    private ProductNormalizer normalizer;
    private ReceiptReviewService service;

    @BeforeEach
    void setUp() {
        receipts = mock(ReceiptRepository.class);
        mappings = new InMemoryProductMappings();
        categories = mock(ProductCategoryRepository.class);
        normalizer = mock(ProductNormalizer.class);

        when(categories.findAll()).thenReturn(List.of(ProductCategory.of(FOOD, "Food"),
                ProductCategory.of(HOUSEHOLD, "Household"), ProductCategory.of(ProductCategoryCode.OTHER, "Other")));

        service = new ReceiptReviewService(receipts, mappings, categories,
                new ReceiptProductResolver(mappings, categories, normalizer),
                new ReceiptValidator(new BigDecimal("0.01"),
                        Clock.fixed(Instant.parse("2026-12-18T00:00:00Z"), ZoneOffset.UTC)));
    }

    @Test
    void correctingAReceiptThatNeedsReviewMakesItValidAndReviewed() {
        final Receipt receipt = normalizedReceipt("SHOP LTD", ReceiptDuplicateStatus.UNIQUE,
                line("MILK 1L", "2", "1.25", "3.00"));
        stored(receipt);

        assertThat(receipt.validationStatus()).isEqualTo(ReceiptValidationStatus.NEEDS_REVIEW);

        final Receipt corrected = service.correct(correction(receipt, "SHOP LTD", "2.50",
                new CorrectedLineItem("MILK 1L", new BigDecimal("2"), new BigDecimal("1.25"), null,
                        new BigDecimal("2.50"))));

        assertThat(corrected.validationStatus()).isEqualTo(ReceiptValidationStatus.VALID);
        assertThat(corrected.validationFindings()).isEmpty();
        assertThat(corrected.reviewed()).isTrue();
        assertThat(corrected.total()).isEqualTo(new BigDecimal("2.50"));
        verify(receipts).update(receipt);
    }

    @Test
    void correctedLinesKeepTheProductOfTheSameDescriptionAndOtherLinesGetAStoredMappingOrOther() {
        final Receipt receipt = normalizedReceipt("SHOP LTD", ReceiptDuplicateStatus.UNIQUE,
                line("MILK 1L", "1", "2.50", "2.50"));
        stored(receipt);
        mappings.saveOrReplace(mapping("Soap Bar", "soap bar", null, "Soap", HOUSEHOLD));

        final Receipt corrected = service.correct(correction(receipt, "SHOP LTD", "6.00",
                new CorrectedLineItem("MILK 1L", null, null, null, new BigDecimal("2.50")),
                new CorrectedLineItem("Soap Bar", null, null, null, new BigDecimal("2.00")),
                new CorrectedLineItem("WIDGET 7", null, null, null, new BigDecimal("1.50"))));

        assertThat(corrected.lineItems()).extracting(ReceiptLineItem::product).containsExactly(
                NormalizedProduct.of("Milk", FOOD),
                NormalizedProduct.of("Soap", HOUSEHOLD),
                NormalizedProduct.of("WIDGET 7", ProductCategoryCode.OTHER));
        verifyNoInteractions(normalizer);
    }

    @Test
    void aReceiptStoredWithoutNormalizedProductsStaysThatWayWhenCorrected() {
        final Receipt receipt = Receipt.create(CreateReceipt.issue(DocumentId.generate(), KnowledgeBaseId.generate(),
                FINGERPRINT, "SHOP LTD", LocalDate.of(2026, 12, 17), null, Currency.getInstance("EUR"),
                List.of(ReceiptLineItem.of("MILK", null, null, null, new BigDecimal("2.50"))), List.of(), List.of(),
                new BigDecimal("2.50")));
        stored(receipt);

        final Receipt corrected = service.correct(correction(receipt, "SHOP LTD", "2.50",
                new CorrectedLineItem("MILK", null, null, null, new BigDecimal("2.50"))));

        assertThat(corrected.lineItems()).noneMatch(ReceiptLineItem::normalized);
    }

    @Test
    void anInvalidCorrectionIsNotStored() {
        final Receipt receipt = normalizedReceipt("SHOP LTD", ReceiptDuplicateStatus.UNIQUE,
                line("MILK 1L", "1", "2.50", "2.50"));
        stored(receipt);

        assertThatThrownBy(() -> service.correct(SubmitReceiptCorrection.issue(receipt.id(), "SHOP LTD", null, null,
                null, List.of(), null))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.correct(correction(receipt, "SHOP LTD", "1.00",
                new CorrectedLineItem(" ", null, null, null, null)))).isInstanceOf(IllegalArgumentException.class);

        verify(receipts, never()).update(any());
    }

    @Test
    void unknownReceiptsAreNotFound() {
        final ReceiptId unknown = ReceiptId.generate();
        when(receipts.findByIdForUpdate(unknown)).thenReturn(Optional.empty());
        when(receipts.findById(unknown)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.displayBy(unknown)).isInstanceOf(ReceiptNotFound.class);
        assertThatThrownBy(() -> service.correct(SubmitReceiptCorrection.issue(unknown, null, null, null, null,
                List.of(), new BigDecimal("1")))).isInstanceOf(ReceiptNotFound.class);
        assertThatThrownBy(() -> service.changeCategory(ChangeLineItemCategory.issue(unknown, 1, FOOD, null)))
                .isInstanceOf(ReceiptNotFound.class);
        assertThatThrownBy(() -> service.confirmDuplicate(ResolveReceiptDuplicate.issue(unknown)))
                .isInstanceOf(ReceiptNotFound.class);
        assertThatThrownBy(() -> service.dismissDuplicate(ResolveReceiptDuplicate.issue(unknown)))
                .isInstanceOf(ReceiptNotFound.class);
    }

    @Test
    void changingACategoryStoresTheMappingAtTheReceiptsMerchantAndKeepsTheProductName() {
        final Receipt receipt = normalizedReceipt("Shop Ltd", ReceiptDuplicateStatus.UNIQUE,
                line("MILK 1L", "1", "2.50", "2.50"), line("milk  1l", "1", "2.50", "2.50"),
                line("BREAD", "1", "1.00", "1.00"));
        stored(receipt);

        final Receipt changed = service.changeCategory(ChangeLineItemCategory.issue(receipt.id(), 1, HOUSEHOLD, null));

        assertThat(changed.lineItems()).extracting(item -> item.product().category())
                .containsExactly(HOUSEHOLD, HOUSEHOLD, FOOD);
        assertThat(changed.lineItems().get(0).product().name()).isEqualTo("Milk");
        assertThat(changed.reviewed()).isTrue();
        assertThat(mappings.byKey.get(ProductMappingKey.of("MILK 1L", "Shop Ltd")))
                .isEqualTo(NormalizedProduct.of("Milk", HOUSEHOLD));
        verify(receipts).update(receipt);
    }

    @Test
    void aCategoryChangeWithoutAMerchantIsStoredForAnyMerchantAndAGivenProductNameIsUsed() {
        final Receipt receipt = normalizedReceipt(null, ReceiptDuplicateStatus.UNIQUE,
                line("MILK 1L", "1", "2.50", "2.50"));
        stored(receipt);

        service.changeCategory(ChangeLineItemCategory.issue(receipt.id(), 1, HOUSEHOLD, "Cleaning milk"));

        assertThat(mappings.byKey.get(ProductMappingKey.forAnyMerchant("MILK 1L")))
                .isEqualTo(NormalizedProduct.of("Cleaning milk", HOUSEHOLD));
        assertThat(receipt.lineItems().get(0).product()).isEqualTo(NormalizedProduct.of("Cleaning milk", HOUSEHOLD));
    }

    @Test
    void aCorrectedCategoryIsAppliedToTheNextMatchingItem() {
        final Receipt receipt = normalizedReceipt("SHOP LTD", ReceiptDuplicateStatus.UNIQUE,
                line("MILK 1L", "1", "2.50", "2.50"));
        stored(receipt);

        service.changeCategory(ChangeLineItemCategory.issue(receipt.id(), 1, HOUSEHOLD, null));

        final ProductResolution next = new ReceiptProductResolver(mappings, categories, normalizer)
                .resolve("Shop Ltd", List.of(ReceiptLineItem.of("milk 1l", null, null, null, new BigDecimal("2.80"))));

        assertThat(next.products().values()).containsExactly(NormalizedProduct.of("Milk", HOUSEHOLD));
        assertThat(next.newMappings()).isEmpty();
        verifyNoInteractions(normalizer);
    }

    @Test
    void aCategoryChangeReplacesAnEarlierMappingOfTheSameKey() {
        final Receipt receipt = normalizedReceipt("SHOP LTD", ReceiptDuplicateStatus.UNIQUE,
                line("MILK 1L", "1", "2.50", "2.50"));
        stored(receipt);
        mappings.saveOrReplace(mapping("MILK 1L", "milk 1l", "shop ltd", "Milk", FOOD));

        service.changeCategory(ChangeLineItemCategory.issue(receipt.id(), 1, HOUSEHOLD, null));

        assertThat(mappings.byKey).hasSize(1);
        assertThat(mappings.byKey.get(ProductMappingKey.of("MILK 1L", "SHOP LTD")).category()).isEqualTo(HOUSEHOLD);
    }

    @Test
    void aCategoryChangeNeedsAKnownCategoryAnExistingLineAndNormalizedItems() {
        final Receipt receipt = normalizedReceipt("SHOP LTD", ReceiptDuplicateStatus.UNIQUE,
                line("MILK 1L", "1", "2.50", "2.50"));
        stored(receipt);
        final Receipt legacy = Receipt.create(CreateReceipt.issue(DocumentId.generate(), KnowledgeBaseId.generate(),
                FINGERPRINT, "SHOP LTD", null, null, null,
                List.of(ReceiptLineItem.of("MILK", null, null, null, null)), List.of(), List.of(), null));
        stored(legacy);

        assertThatThrownBy(() -> service.changeCategory(
                ChangeLineItemCategory.issue(receipt.id(), 1, ProductCategoryCode.of("GADGETS"), null)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("GADGETS");
        assertThatThrownBy(() -> service.changeCategory(ChangeLineItemCategory.issue(receipt.id(), 2, FOOD, null)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.changeCategory(ChangeLineItemCategory.issue(legacy.id(), 1, FOOD, null)))
                .isInstanceOf(ReceiptReviewConflict.class);

        assertThat(mappings.byKey).isEmpty();
        verify(receipts, never()).update(any());
    }

    @Test
    void confirmingASuspectedDuplicateStoresItAsConfirmed() {
        final Receipt receipt = suspectedDuplicate();
        stored(receipt);

        final Receipt confirmed = service.confirmDuplicate(ResolveReceiptDuplicate.issue(receipt.id()));

        assertThat(confirmed.duplicateStatus()).isEqualTo(ReceiptDuplicateStatus.CONFIRMED);
        assertThat(confirmed.reviewed()).isTrue();
        verify(receipts).update(receipt);
    }

    @Test
    void dismissingASuspectedDuplicateStoresItAsUniqueWithoutAnOriginal() {
        final Receipt receipt = suspectedDuplicate();
        stored(receipt);

        final Receipt dismissed = service.dismissDuplicate(ResolveReceiptDuplicate.issue(receipt.id()));

        assertThat(dismissed.duplicateStatus()).isEqualTo(ReceiptDuplicateStatus.UNIQUE);
        assertThat(dismissed.duplicateOf()).isNull();
        assertThat(dismissed.reviewed()).isTrue();
        verify(receipts).update(receipt);
    }

    @Test
    void aReceiptThatIsNotASuspectedDuplicateCannotBeResolved() {
        final Receipt receipt = normalizedReceipt("SHOP LTD", ReceiptDuplicateStatus.UNIQUE,
                line("MILK 1L", "1", "2.50", "2.50"));
        stored(receipt);

        assertThatThrownBy(() -> service.confirmDuplicate(ResolveReceiptDuplicate.issue(receipt.id())))
                .isInstanceOf(ReceiptReviewConflict.class);
        assertThatThrownBy(() -> service.dismissDuplicate(ResolveReceiptDuplicate.issue(receipt.id())))
                .isInstanceOf(ReceiptReviewConflict.class);

        verify(receipts, never()).update(any());
    }

    @Test
    void displayingReturnsWhatTheRepositoryFinds() {
        final Receipt receipt = suspectedDuplicate();
        final ReceiptFilter filter = ReceiptFilter.of(null, ReceiptValidationStatus.NEEDS_REVIEW,
                ReceiptDuplicateStatus.SUSPECTED);
        when(receipts.findAll(filter)).thenReturn(List.of(receipt));
        when(receipts.findById(receipt.id())).thenReturn(Optional.of(receipt));

        assertThat(service.displayAll(filter)).containsExactly(receipt);
        assertThat(service.displayBy(receipt.id())).isSameAs(receipt);
        assertThat(service.displayCategories()).extracting(ProductCategory::code)
                .containsExactly(FOOD, HOUSEHOLD, ProductCategoryCode.OTHER);
    }

    private void stored(final Receipt receipt) {
        when(receipts.findByIdForUpdate(receipt.id())).thenReturn(Optional.of(receipt));
        when(receipts.findById(receipt.id())).thenReturn(Optional.of(receipt));
    }

    private static SubmitReceiptCorrection correction(final Receipt receipt, final String merchant,
                                                      final String total, final CorrectedLineItem... lines) {
        return SubmitReceiptCorrection.issue(receipt.id(), merchant, LocalDate.of(2026, 12, 17), null,
                Currency.getInstance("EUR"), List.of(lines), new BigDecimal(total));
    }

    private static ReceiptLineItem line(final String description, final String quantity, final String unitPrice,
                                        final String lineTotal) {
        return ReceiptLineItem.of(description, new BigDecimal(quantity), new BigDecimal(unitPrice), null,
                new BigDecimal(lineTotal));
    }

    /**
     * A receipt as the extraction stores it: validated, duplicate-checked, normalized (every line to {@code FOOD}).
     */
    private static Receipt normalizedReceipt(final String merchant, final ReceiptDuplicateStatus duplicateStatus,
                                             final ReceiptLineItem... lines) {
        final BigDecimal total = List.of(lines).stream().map(ReceiptLineItem::lineTotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        final Receipt receipt = Receipt.create(CreateReceipt.issue(DocumentId.generate(), KnowledgeBaseId.generate(),
                FINGERPRINT, merchant, LocalDate.of(2026, 12, 17), null, Currency.getInstance("EUR"), List.of(lines),
                List.of(), List.of(), total));

        receipt.validate(new ReceiptValidator(new BigDecimal("0.01"),
                Clock.fixed(Instant.parse("2026-12-18T00:00:00Z"), ZoneOffset.UTC)));
        receipt.normalizeProducts(item -> NormalizedProduct.of(item.description().toLowerCase().startsWith("milk")
                ? "Milk" : "Bread", FOOD));

        if (duplicateStatus == ReceiptDuplicateStatus.UNIQUE) {
            receipt.checkDuplicates(new ReceiptDuplicateDetector(),
                    List.of());
        }

        return receipt;
    }

    private static Receipt suspectedDuplicate() {
        return Receipt.empty().id(ReceiptId.generate()).documentId(DocumentId.generate())
                .knowledgeBaseId(KnowledgeBaseId.generate()).contentFingerprint(FINGERPRINT)
                .total(BigDecimal.TEN).duplicateStatus(ReceiptDuplicateStatus.SUSPECTED)
                .duplicateOf(ReceiptId.generate()).validationStatus(ReceiptValidationStatus.NEEDS_REVIEW)
                .validationFindings(List.of(ReceiptValidationFinding.of(ReceiptValidationCode.MISSING_MERCHANT, null,
                        "The merchant name is not printed or blank")))
                .create();
    }

    private static ProductMapping mapping(final String printed, final String printedKey, final String merchantKey,
                                          final String productName, final ProductCategoryCode category) {
        return ProductMapping.create(CreateProductMapping.issue(ProductMappingKey.from(printedKey, merchantKey),
                NormalizedProduct.of(productName, category)));
    }

    /**
     * A product mapping store that behaves like the real one: one mapping per key, replaced by a later save.
     */
    private static final class InMemoryProductMappings implements ProductMappingRepository {

        private final Map<ProductMappingKey, NormalizedProduct> byKey = new HashMap<>();

        @Override
        public boolean saveIfAbsent(final ProductMapping mapping) {
            return byKey.putIfAbsent(mapping.key(), mapping.product()) == null;
        }

        @Override
        public void saveOrReplace(final ProductMapping mapping) {
            byKey.put(mapping.key(), mapping.product());
        }

        @Override
        public Optional<ProductMapping> findByKey(final ProductMappingKey key) {
            return Optional.ofNullable(byKey.get(key))
                    .map(product -> ProductMapping.create(CreateProductMapping.issue(key, product)));
        }

        @Override
        public List<ProductMapping> findAllByKeys(final Collection<ProductMappingKey> keys) {
            return keys.stream().filter(byKey::containsKey)
                    .map(key -> ProductMapping.create(CreateProductMapping.issue(key, byKey.get(key)))).toList();
        }
    }
}
