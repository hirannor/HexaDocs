package io.github.hirannor.hexadocs.domain.receipt;

import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;
import io.github.hirannor.hexadocs.domain.product.NormalizedProduct;
import io.github.hirannor.hexadocs.domain.product.ProductCategoryCode;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Currency;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ReceiptTest {

    private static final ContentFingerprint FINGERPRINT = ContentFingerprint.of(new byte[]{1, 2, 3});
    private static final ProductCategoryCode FOOD = ProductCategoryCode.of("FOOD");
    private static final ProductCategoryCode HOUSEHOLD = ProductCategoryCode.of("HOUSEHOLD");

    private final DocumentId documentId = DocumentId.generate();
    private final KnowledgeBaseId knowledgeBaseId = KnowledgeBaseId.generate();

    @Test
    void createKeepsEveryPrintedValueAsGiven() {
        final ReceiptLineItem milk = ReceiptLineItem.of("MILK 1L", new BigDecimal("2"), new BigDecimal("1.25"),
                null, new BigDecimal("2.50"));

        final Receipt receipt = Receipt.create(CreateReceipt.issue(documentId, knowledgeBaseId, FINGERPRINT, "SHOP LTD",
                LocalDate.of(2026, 12, 17), LocalTime.of(10, 52), Currency.getInstance("EUR"), List.of(milk),
                List.of(ReceiptAdjustment.of("COUPON", new BigDecimal("-0.50"))),
                List.of(ReceiptTax.of("VAT A", new BigDecimal("27"), new BigDecimal("0.43"))),
                new BigDecimal("2.00")));

        assertThat(receipt.id()).isNotNull();
        assertThat(receipt.documentId()).isEqualTo(documentId);
        assertThat(receipt.knowledgeBaseId()).isEqualTo(knowledgeBaseId);
        assertThat(receipt.merchantName()).isEqualTo("SHOP LTD");
        assertThat(receipt.purchaseDate()).isEqualTo(LocalDate.of(2026, 12, 17));
        assertThat(receipt.purchaseTime()).isEqualTo(LocalTime.of(10, 52));
        assertThat(receipt.currency()).isEqualTo(Currency.getInstance("EUR"));
        assertThat(receipt.lineItems()).containsExactly(milk);
        assertThat(receipt.adjustments()).extracting(ReceiptAdjustment::amount)
                .containsExactly(new BigDecimal("-0.50"));
        assertThat(receipt.taxes()).extracting(ReceiptTax::label).containsExactly("VAT A");
        assertThat(receipt.total()).isEqualTo(new BigDecimal("2.00"));
    }

    @Test
    void receiptWithOnlyATotalIsValid() {
        final Receipt receipt = receipt(List.of(), new BigDecimal("100.00"));

        assertThat(receipt.lineItems()).isEmpty();
        assertThat(receipt.total()).isEqualTo(new BigDecimal("100.00"));
    }

    @Test
    void receiptWithOnlyLineItemsIsValid() {
        final Receipt receipt = receipt(List.of(ReceiptLineItem.of("BREAD", null, null, null, null)), null);

        assertThat(receipt.total()).isNull();
    }

    @Test
    void receiptWithNeitherLineItemsNorATotalIsRejected() {
        assertThatThrownBy(() -> receipt(List.of(), null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Receipt has neither line items nor a total");
    }

    @Test
    void listsAreCopied() {
        final List<ReceiptLineItem> lineItems = new ArrayList<>(List.of(ReceiptLineItem.of("BREAD", null, null, null,
                null)));
        final Receipt receipt = receipt(lineItems, null);

        lineItems.clear();

        assertThat(receipt.lineItems()).hasSize(1);
    }

    @Test
    void newReceiptHasNoNormalizedProducts() {
        final Receipt receipt = receipt(List.of(ReceiptLineItem.of("MILK", null, null, null, BigDecimal.ONE)), null);

        assertThat(receipt.lineItems()).extracting(ReceiptLineItem::product).containsExactly((NormalizedProduct) null);
    }

    @Test
    void normalizeProductsGivesEveryLineItemItsProductAndKeepsThePrintedValues() {
        final Receipt receipt = receipt(List.of(
                ReceiptLineItem.of("TEJ 2,8% 1L", new BigDecimal("2"), new BigDecimal("1.25"), new BigDecimal("-0.10"),
                        new BigDecimal("2.40")),
                ReceiptLineItem.of("JAR MOSOGATO", null, null, null, new BigDecimal("3.00"))),
                new BigDecimal("5.40"));
        receipt.validate(new ReceiptValidator(new BigDecimal("0.01"),
                Clock.fixed(Instant.parse("2026-12-18T00:00:00Z"), ZoneOffset.UTC)));
        final ReceiptValidationStatus validated = receipt.validationStatus();

        receipt.normalizeProducts(item -> item.description().startsWith("TEJ")
                ? NormalizedProduct.of("Milk", FOOD) : NormalizedProduct.of("Dish soap", HOUSEHOLD));

        assertThat(receipt.lineItems()).containsExactly(
                ReceiptLineItem.of("TEJ 2,8% 1L", new BigDecimal("2"), new BigDecimal("1.25"),
                        new BigDecimal("-0.10"), new BigDecimal("2.40"), NormalizedProduct.of("Milk", FOOD)),
                ReceiptLineItem.of("JAR MOSOGATO", null, null, null, new BigDecimal("3.00"),
                        NormalizedProduct.of("Dish soap", HOUSEHOLD)));
        assertThat(receipt.total()).isEqualTo(new BigDecimal("5.40"));
        assertThat(receipt.validationStatus()).isEqualTo(validated);
    }

    @Test
    void normalizeProductsWithoutAProductForEveryItemIsRejectedAndChangesNothing() {
        final Receipt receipt = receipt(List.of(ReceiptLineItem.of("MILK", null, null, null, BigDecimal.ONE),
                ReceiptLineItem.of("BREAD", null, null, null, BigDecimal.ONE)), null);

        assertThatThrownBy(() -> receipt.normalizeProducts(item -> item.description().equals("MILK")
                ? NormalizedProduct.of("Milk", FOOD) : null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("No normalized product for receipt line item: BREAD");
        assertThat(receipt.lineItems()).noneMatch(ReceiptLineItem::normalized);
    }

    @Test
    void storedReceiptHasEitherEveryOrNoLineItemNormalized() {
        final ReceiptLineItem normalized = ReceiptLineItem.of("MILK", null, null, null, BigDecimal.ONE,
                NormalizedProduct.of("Milk", FOOD));
        final ReceiptLineItem notNormalized = ReceiptLineItem.of("BREAD", null, null, null, BigDecimal.ONE);

        assertThat(receipt(List.of(normalized), null).lineItems()).allMatch(ReceiptLineItem::normalized);
        assertThatThrownBy(() -> receipt(List.of(normalized, notNormalized), null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Either every line item of a receipt is normalized or none is");
    }

    @Test
    void normalizedProductNeedsANameAndACategory() {
        assertThatThrownBy(() -> NormalizedProduct.of(" ", FOOD)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> NormalizedProduct.of("Milk", null)).isInstanceOf(NullPointerException.class);
    }

    @Test
    void lineItemNeedsADescription() {
        assertThatThrownBy(() -> ReceiptLineItem.of(" ", null, null, null, BigDecimal.ONE))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void adjustmentAndTaxNeedAnAmount() {
        assertThatThrownBy(() -> ReceiptAdjustment.of("COUPON", null)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> ReceiptTax.of("VAT", null, null)).isInstanceOf(NullPointerException.class);
    }

    @Test
    void newReceiptIsPendingWithoutFindings() {
        final Receipt receipt = receipt(List.of(), new BigDecimal("100.00"));

        assertThat(receipt.validationStatus()).isEqualTo(ReceiptValidationStatus.PENDING);
        assertThat(receipt.validationFindings()).isEmpty();
    }

    @Test
    void validateRecordsTheOutcomeAndEachRunReplacesTheEarlierOne() {
        final Clock clock = Clock.fixed(Instant.parse("2026-12-17T12:00:00Z"), ZoneOffset.UTC);
        final Receipt receipt = Receipt.create(CreateReceipt.issue(documentId, knowledgeBaseId, FINGERPRINT, "SHOP",
                LocalDate.of(2026, 12, 17), null, Currency.getInstance("EUR"),
                List.of(ReceiptLineItem.of("MILK", null, null, null, new BigDecimal("10.00"))), List.of(), List.of(),
                new BigDecimal("10.01")));

        receipt.validate(new ReceiptValidator(new BigDecimal("0.01"), clock));
        assertThat(receipt.validationStatus()).isEqualTo(ReceiptValidationStatus.VALID);
        assertThat(receipt.validationFindings()).isEmpty();

        receipt.validate(new ReceiptValidator(BigDecimal.ZERO, clock));
        assertThat(receipt.validationStatus()).isEqualTo(ReceiptValidationStatus.NEEDS_REVIEW);
        assertThat(receipt.validationFindings()).extracting(ReceiptValidationFinding::code)
                .containsExactly(ReceiptValidationCode.TOTAL_MISMATCH);

        receipt.validate(new ReceiptValidator(new BigDecimal("0.01"), clock));
        assertThat(receipt.validationStatus()).isEqualTo(ReceiptValidationStatus.VALID);
        assertThat(receipt.validationFindings()).isEmpty();
    }

    @Test
    void validateKeepsEveryPrintedValue() {
        final Receipt receipt = receipt(List.of(ReceiptLineItem.of("MILK", null, null, null, new BigDecimal("1.00"))),
                new BigDecimal("5.00"));

        receipt.validate(new ReceiptValidator(new BigDecimal("0.01"), Clock.systemUTC()));

        assertThat(receipt.total()).isEqualTo(new BigDecimal("5.00"));
        assertThat(receipt.lineItems()).extracting(ReceiptLineItem::lineTotal).containsExactly(new BigDecimal("1.00"));
    }

    @Test
    void validationFindingsGoWithTheNeedsReviewStatusOnly() {
        final ReceiptValidationFinding finding = ReceiptValidationFinding.of(ReceiptValidationCode.MISSING_TOTAL,
                null, "The receipt total is not printed");
        final ReceiptBuilder builder = Receipt.empty().id(ReceiptId.generate()).documentId(documentId)
                .knowledgeBaseId(knowledgeBaseId).contentFingerprint(FINGERPRINT).total(BigDecimal.ONE);

        assertThat(builder.validationStatus(ReceiptValidationStatus.NEEDS_REVIEW)
                .validationFindings(List.of(finding)).create().validationFindings()).containsExactly(finding);
        assertThatThrownBy(() -> builder.validationStatus(ReceiptValidationStatus.NEEDS_REVIEW)
                .validationFindings(List.of()).create()).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> builder.validationStatus(ReceiptValidationStatus.VALID)
                .validationFindings(List.of(finding)).create()).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> builder.validationStatus(ReceiptValidationStatus.PENDING)
                .validationFindings(List.of(finding)).create()).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void newReceiptKeepsItsFingerprintAndIsPendingWithoutAnOriginal() {
        final Receipt receipt = receipt(List.of(), new BigDecimal("100.00"));

        assertThat(receipt.contentFingerprint()).isEqualTo(FINGERPRINT);
        assertThat(receipt.duplicateStatus()).isEqualTo(ReceiptDuplicateStatus.PENDING);
        assertThat(receipt.duplicateOf()).isNull();
    }

    @Test
    void checkDuplicatesRecordsTheOutcomeAndKeepsThePrintedValues() {
        final Receipt original = receipt(List.of(), new BigDecimal("100.00"));
        final Receipt copy = Receipt.create(CreateReceipt.issue(DocumentId.generate(), knowledgeBaseId,
                FINGERPRINT, "OTHER", null, null, null, List.of(), List.of(), List.of(), new BigDecimal("5.00")));

        copy.checkDuplicates(new ReceiptDuplicateDetector(), List.of(original));

        assertThat(copy.duplicateStatus()).isEqualTo(ReceiptDuplicateStatus.CONFIRMED);
        assertThat(copy.duplicateOf()).isEqualTo(original.id());
        assertThat(copy.merchantName()).isEqualTo("OTHER");
        assertThat(copy.total()).isEqualTo(new BigDecimal("5.00"));

        copy.checkDuplicates(new ReceiptDuplicateDetector(), List.of());

        assertThat(copy.duplicateStatus()).isEqualTo(ReceiptDuplicateStatus.UNIQUE);
        assertThat(copy.duplicateOf()).isNull();
    }

    @Test
    void aReceiptRefersToAnOriginalExactlyWhenItIsADuplicate() {
        final ReceiptId receiptId = ReceiptId.generate();
        final ReceiptId originalId = ReceiptId.generate();
        final ReceiptBuilder builder = Receipt.empty().id(receiptId).documentId(documentId)
                .knowledgeBaseId(knowledgeBaseId).contentFingerprint(FINGERPRINT).total(BigDecimal.ONE);

        assertThat(builder.duplicateStatus(ReceiptDuplicateStatus.SUSPECTED).duplicateOf(originalId).create()
                .duplicateOf()).isEqualTo(originalId);
        assertThat(builder.duplicateStatus(ReceiptDuplicateStatus.CONFIRMED).duplicateOf(originalId).create()
                .duplicateOf()).isEqualTo(originalId);
        assertThatThrownBy(() -> builder.duplicateStatus(ReceiptDuplicateStatus.CONFIRMED).duplicateOf(null)
                .create()).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> builder.duplicateStatus(ReceiptDuplicateStatus.UNIQUE).duplicateOf(originalId)
                .create()).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> builder.duplicateStatus(ReceiptDuplicateStatus.PENDING).duplicateOf(originalId)
                .create()).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> builder.duplicateStatus(ReceiptDuplicateStatus.SUSPECTED).duplicateOf(receiptId)
                .create()).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void receiptNeedsAContentFingerprint() {
        assertThatThrownBy(() -> Receipt.empty().id(ReceiptId.generate()).documentId(documentId)
                .knowledgeBaseId(knowledgeBaseId).total(BigDecimal.ONE).create())
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void findingNeedsACodeAMessageAndAPositiveLineNumber() {
        assertThatThrownBy(() -> ReceiptValidationFinding.of(null, null, "x")).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> ReceiptValidationFinding.of(ReceiptValidationCode.MISSING_TOTAL, null, " "))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ReceiptValidationFinding.of(ReceiptValidationCode.LINE_TOTAL_MISSING, 0, "x"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void correctionReplacesTheValuesValidatesAgainAndRecordsTheReview() {
        final ReceiptValidator validator = validator();
        final Receipt receipt = shopReceipt(List.of(milk(new BigDecimal("3.00"))), new BigDecimal("3.00"));
        receipt.validate(validator);
        receipt.checkDuplicates(new ReceiptDuplicateDetector(), List.of());
        final Instant reviewedAt = Instant.parse("2026-12-18T10:00:00Z");

        assertThat(receipt.validationStatus()).isEqualTo(ReceiptValidationStatus.NEEDS_REVIEW);
        assertThat(receipt.reviewed()).isFalse();

        receipt.correct(CorrectReceipt.issue("CORNER SHOP", LocalDate.of(2026, 12, 16), LocalTime.of(9, 30),
                Currency.getInstance("EUR"), List.of(milk(new BigDecimal("2.50"))), new BigDecimal("2.50")),
                validator, reviewedAt);

        assertThat(receipt.validationStatus()).isEqualTo(ReceiptValidationStatus.VALID);
        assertThat(receipt.validationFindings()).isEmpty();
        assertThat(receipt.merchantName()).isEqualTo("CORNER SHOP");
        assertThat(receipt.purchaseDate()).isEqualTo(LocalDate.of(2026, 12, 16));
        assertThat(receipt.purchaseTime()).isEqualTo(LocalTime.of(9, 30));
        assertThat(receipt.total()).isEqualTo(new BigDecimal("2.50"));
        assertThat(receipt.lineItems()).extracting(ReceiptLineItem::lineTotal).containsExactly(new BigDecimal("2.50"));
        assertThat(receipt.reviewed()).isTrue();
        assertThat(receipt.reviewedAt()).isEqualTo(reviewedAt);
        assertThat(receipt.duplicateStatus()).isEqualTo(ReceiptDuplicateStatus.UNIQUE);
        assertThat(receipt.contentFingerprint()).isEqualTo(FINGERPRINT);
    }

    @Test
    void aCorrectionThatStillDoesNotAddUpKeepsTheReceiptInReviewWithNewFindings() {
        final ReceiptValidator validator = validator();
        final Receipt receipt = shopReceipt(List.of(milk(new BigDecimal("3.00"))), new BigDecimal("3.00"));
        receipt.validate(validator);

        receipt.correct(CorrectReceipt.issue("SHOP LTD", LocalDate.of(2026, 12, 17), null,
                Currency.getInstance("EUR"), List.of(milk(new BigDecimal("2.50"))), new BigDecimal("9.99")),
                validator, Instant.now());

        assertThat(receipt.validationStatus()).isEqualTo(ReceiptValidationStatus.NEEDS_REVIEW);
        assertThat(receipt.validationFindings()).extracting(ReceiptValidationFinding::code)
                .containsExactly(ReceiptValidationCode.TOTAL_MISMATCH);
        assertThat(receipt.reviewed()).isTrue();
    }

    @Test
    void anInvalidCorrectionChangesNothing() {
        final ReceiptValidator validator = validator();
        final Receipt receipt = shopReceipt(List.of(milk(new BigDecimal("2.50"))), new BigDecimal("2.50"));
        receipt.validate(validator);

        assertThatThrownBy(() -> receipt.correct(CorrectReceipt.issue("OTHER", null, null, null, List.of(), null),
                validator, Instant.now()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Receipt has neither line items nor a total");

        assertThat(receipt.merchantName()).isEqualTo("SHOP LTD");
        assertThat(receipt.lineItems()).hasSize(1);
        assertThat(receipt.validationStatus()).isEqualTo(ReceiptValidationStatus.VALID);
        assertThat(receipt.reviewed()).isFalse();
    }

    @Test
    void aNormalizedReceiptNeedsNormalizedLineItemsInACorrection() {
        final ReceiptValidator validator = validator();
        final Receipt receipt = shopReceipt(List.of(milk(new BigDecimal("2.50"))), new BigDecimal("2.50"));
        receipt.normalizeProducts(item -> NormalizedProduct.of("Milk", FOOD));

        assertThatThrownBy(() -> receipt.correct(CorrectReceipt.issue("SHOP LTD", null, null, null,
                List.of(milk(new BigDecimal("2.50"))), new BigDecimal("2.50")), validator, Instant.now()))
                .isInstanceOf(IllegalArgumentException.class);

        receipt.correct(CorrectReceipt.issue("SHOP LTD", null, null, null,
                List.of(milk(new BigDecimal("2.50")).normalizedTo(NormalizedProduct.of("Milk", FOOD))),
                new BigDecimal("2.50")), validator, Instant.now());

        assertThat(receipt.lineItems()).allMatch(ReceiptLineItem::normalized);
        assertThat(receipt.reviewed()).isTrue();
    }

    @Test
    void changingAProductFilesEveryLineWithTheSamePrintedNameAndRecordsTheReview() {
        final Receipt receipt = shopReceipt(List.of(milk(new BigDecimal("2.50")),
                ReceiptLineItem.of("  milk 1l ", null, null, null, new BigDecimal("1.00")),
                ReceiptLineItem.of("SOAP", null, null, null, new BigDecimal("1.00"))), new BigDecimal("4.50"));
        receipt.normalizeProducts(item -> NormalizedProduct.of(item.description().strip(), FOOD));
        final Instant reviewedAt = Instant.parse("2026-12-18T11:00:00Z");

        receipt.changeProduct(1, NormalizedProduct.of("Milk", HOUSEHOLD), reviewedAt);

        assertThat(receipt.lineItems()).extracting(item -> item.product().category())
                .containsExactly(HOUSEHOLD, HOUSEHOLD, FOOD);
        assertThat(receipt.lineItems()).extracting(ReceiptLineItem::lineTotal)
                .containsExactly(new BigDecimal("2.50"), new BigDecimal("1.00"), new BigDecimal("1.00"));
        assertThat(receipt.reviewedAt()).isEqualTo(reviewedAt);
    }

    @Test
    void changingAProductNeedsNormalizedLineItemsAndAnExistingLine() {
        final Receipt receipt = shopReceipt(List.of(milk(new BigDecimal("2.50"))), new BigDecimal("2.50"));

        assertThatThrownBy(() -> receipt.changeProduct(1, NormalizedProduct.of("Milk", FOOD), Instant.now()))
                .isInstanceOf(ReceiptReviewConflict.class);

        receipt.normalizeProducts(item -> NormalizedProduct.of("Milk", FOOD));

        assertThatThrownBy(() -> receipt.changeProduct(0, NormalizedProduct.of("Milk", FOOD), Instant.now()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> receipt.changeProduct(2, NormalizedProduct.of("Milk", FOOD), Instant.now()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(receipt.reviewed()).isFalse();
    }

    @Test
    void confirmingASuspectedDuplicateKeepsItsOriginal() {
        final ReceiptId originalId = ReceiptId.generate();
        final Receipt receipt = suspectedDuplicateOf(originalId);
        final Instant reviewedAt = Instant.parse("2026-12-18T12:00:00Z");

        receipt.confirmDuplicate(reviewedAt);

        assertThat(receipt.duplicateStatus()).isEqualTo(ReceiptDuplicateStatus.CONFIRMED);
        assertThat(receipt.duplicateOf()).isEqualTo(originalId);
        assertThat(receipt.reviewedAt()).isEqualTo(reviewedAt);
    }

    @Test
    void dismissingASuspectedDuplicateMakesItUniqueWithoutAnOriginal() {
        final Receipt receipt = suspectedDuplicateOf(ReceiptId.generate());

        receipt.dismissDuplicate(Instant.parse("2026-12-18T12:00:00Z"));

        assertThat(receipt.duplicateStatus()).isEqualTo(ReceiptDuplicateStatus.UNIQUE);
        assertThat(receipt.duplicateOf()).isNull();
        assertThat(receipt.reviewed()).isTrue();
    }

    @Test
    void onlyASuspectedDuplicateCanBeResolved() {
        for (final ReceiptDuplicateStatus status : List.of(ReceiptDuplicateStatus.PENDING,
                ReceiptDuplicateStatus.UNIQUE, ReceiptDuplicateStatus.CONFIRMED)) {
            final Receipt receipt = Receipt.empty().id(ReceiptId.generate()).documentId(documentId)
                    .knowledgeBaseId(knowledgeBaseId).contentFingerprint(FINGERPRINT).total(BigDecimal.ONE)
                    .duplicateStatus(status)
                    .duplicateOf(status == ReceiptDuplicateStatus.CONFIRMED ? ReceiptId.generate() : null).create();

            assertThatThrownBy(() -> receipt.confirmDuplicate(Instant.now()))
                    .isInstanceOf(ReceiptReviewConflict.class);
            assertThatThrownBy(() -> receipt.dismissDuplicate(Instant.now()))
                    .isInstanceOf(ReceiptReviewConflict.class);
            assertThat(receipt.reviewed()).isFalse();
            assertThat(receipt.duplicateStatus()).isEqualTo(status);
        }
    }

    private Receipt suspectedDuplicateOf(final ReceiptId originalId) {
        return Receipt.empty().id(ReceiptId.generate()).documentId(documentId).knowledgeBaseId(knowledgeBaseId)
                .contentFingerprint(FINGERPRINT).total(BigDecimal.ONE)
                .duplicateStatus(ReceiptDuplicateStatus.SUSPECTED).duplicateOf(originalId).create();
    }

    private static ReceiptValidator validator() {
        return new ReceiptValidator(new BigDecimal("0.01"),
                Clock.fixed(Instant.parse("2026-12-18T00:00:00Z"), ZoneOffset.UTC));
    }

    private static ReceiptLineItem milk(final BigDecimal lineTotal) {
        return ReceiptLineItem.of("MILK 1L", new BigDecimal("2"), new BigDecimal("1.25"), null, lineTotal);
    }

    private Receipt shopReceipt(final List<ReceiptLineItem> lineItems, final BigDecimal total) {
        return Receipt.create(CreateReceipt.issue(documentId, knowledgeBaseId, FINGERPRINT, "SHOP LTD",
                LocalDate.of(2026, 12, 17), null, Currency.getInstance("EUR"), lineItems, List.of(), List.of(),
                total));
    }

    private Receipt receipt(final List<ReceiptLineItem> lineItems, final BigDecimal total) {
        return Receipt.create(CreateReceipt.issue(documentId, knowledgeBaseId, FINGERPRINT, null, null, null, null,
                lineItems,
                List.of(), List.of(), total));
    }
}
