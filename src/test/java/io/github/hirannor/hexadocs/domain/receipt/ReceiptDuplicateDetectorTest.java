package io.github.hirannor.hexadocs.domain.receipt;

import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Currency;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ReceiptDuplicateDetectorTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 17);
    private static final Currency HUF = Currency.getInstance("HUF");

    private final KnowledgeBaseId knowledgeBaseId = KnowledgeBaseId.generate();
    private final ReceiptDuplicateDetector detector = new ReceiptDuplicateDetector();

    // Acceptance criterion: the same file uploaded twice
    @Test
    void sameFileUploadedAgainIsConfirmed() {
        final Receipt first = shopReceipt(file(1)).create();
        final Receipt second = shopReceipt(file(1)).create();

        assertThat(detector.detect(second, List.of(first)))
                .isEqualTo(ReceiptDuplication.confirmedDuplicateOf(first.id()));
    }

    @Test
    void sameFileIsConfirmedEvenIfTheExtractedDataDiffers() {
        final Receipt first = shopReceipt(file(1)).create();
        final Receipt second = shopReceipt(file(1)).merchantName("SOMETHING ELSE").total(new BigDecimal("1"))
                .create();

        assertThat(detector.detect(second, List.of(first)).status()).isEqualTo(ReceiptDuplicateStatus.CONFIRMED);
    }

    @Test
    void confirmedDuplicateRefersToTheEarliestIdenticalFile() {
        final Receipt original = shopReceipt(file(1)).create();
        final Receipt copy = shopReceipt(file(1)).duplicateStatus(ReceiptDuplicateStatus.CONFIRMED)
                .duplicateOf(original.id()).create();

        assertThat(detector.detect(shopReceipt(file(1)).create(), List.of(original, copy)).original())
                .isEqualTo(original.id());
    }

    @Test
    void identicalFileWinsOverAnEarlierDataMatch() {
        final Receipt dataMatch = shopReceipt(file(1)).create();
        final Receipt identical = shopReceipt(file(2)).create();

        assertThat(detector.detect(shopReceipt(file(2)).create(), List.of(dataMatch, identical)))
                .isEqualTo(ReceiptDuplication.confirmedDuplicateOf(identical.id()));
    }

    // Acceptance criterion: the same receipt photographed twice
    @Test
    void differentFileWithTheSameReceiptDataIsOnlySuspected() {
        final Receipt photo = shopReceipt(file(1)).create();
        final Receipt secondPhoto = shopReceipt(file(2)).create();

        assertThat(detector.detect(secondPhoto, List.of(photo)))
                .isEqualTo(ReceiptDuplication.suspectedDuplicateOf(photo.id()));
    }

    // Acceptance criterion: two purchases at the same merchant on the same day with different totals
    @Test
    void sameMerchantAndDayWithADifferentTotalIsNotFlagged() {
        final Receipt morning = shopReceipt(file(1)).total(new BigDecimal("1150")).create();
        final Receipt evening = shopReceipt(file(2)).total(new BigDecimal("2300"))
                .lineItems(List.of(line("700"), line("1600"))).create();

        assertThat(detector.detect(evening, List.of(morning))).isEqualTo(ReceiptDuplication.unique());
    }

    @Test
    void noCandidatesIsUnique() {
        assertThat(detector.detect(shopReceipt(file(1)).create(), List.of())).isEqualTo(ReceiptDuplication.unique());
    }

    @Test
    void merchantNamesAreComparedWithoutCasePunctuationOrSpacingButWithTheirAccents() {
        final Receipt earlier = shopReceipt(file(1)).merchantName("SPAR Magyarország Kft.").create();
        final Receipt later = shopReceipt(file(2)).merchantName("spar  magyarorszag kft").create();
        final Receipt sameLetters = shopReceipt(file(3)).merchantName(" Spar-Magyarország KFT ").create();

        assertThat(detector.detect(later, List.of(earlier)).status()).isEqualTo(ReceiptDuplicateStatus.UNIQUE);
        assertThat(detector.detect(sameLetters, List.of(earlier)).status())
                .isEqualTo(ReceiptDuplicateStatus.SUSPECTED);
    }

    @Test
    void differentMerchantDateOrCurrencyIsNotFlagged() {
        final Receipt earlier = shopReceipt(file(1)).create();

        assertThat(detector.detect(shopReceipt(file(2)).merchantName("OTHER SHOP").create(), List.of(earlier))
                .status()).isEqualTo(ReceiptDuplicateStatus.UNIQUE);
        assertThat(detector.detect(shopReceipt(file(2)).purchaseDate(DAY.plusDays(1)).create(), List.of(earlier))
                .status()).isEqualTo(ReceiptDuplicateStatus.UNIQUE);
        assertThat(detector.detect(shopReceipt(file(2)).currency(Currency.getInstance("EUR")).create(),
                List.of(earlier)).status()).isEqualTo(ReceiptDuplicateStatus.UNIQUE);
    }

    @Test
    void totalsAreComparedByValue() {
        final Receipt earlier = shopReceipt(file(1)).total(new BigDecimal("1150")).create();
        final Receipt later = shopReceipt(file(2)).total(new BigDecimal("1150.00"))
                .lineItems(List.of(line("700.00"), line("450.0"))).create();

        assertThat(detector.detect(later, List.of(earlier)).status()).isEqualTo(ReceiptDuplicateStatus.SUSPECTED);
    }

    @Test
    void printedTimesMustAgreeToTheMinute() {
        final Receipt earlier = shopReceipt(file(1)).purchaseTime(LocalTime.of(10, 52, 41)).create();

        assertThat(detector.detect(shopReceipt(file(2)).purchaseTime(LocalTime.of(10, 52)).create(),
                List.of(earlier)).status()).isEqualTo(ReceiptDuplicateStatus.SUSPECTED);
        assertThat(detector.detect(shopReceipt(file(2)).purchaseTime(LocalTime.of(10, 53)).create(),
                List.of(earlier)).status()).isEqualTo(ReceiptDuplicateStatus.UNIQUE);
    }

    @Test
    void aTimePrintedOnOnlyOneReceiptDoesNotRuleOutAMatch() {
        final Receipt earlier = shopReceipt(file(1)).purchaseTime(null).create();

        assertThat(detector.detect(shopReceipt(file(2)).purchaseTime(LocalTime.of(18, 5)).create(),
                List.of(earlier)).status()).isEqualTo(ReceiptDuplicateStatus.SUSPECTED);
    }

    @Test
    void lineTotalsMustAgreeInAnyOrderWhenBothReceiptsAreFullyPriced() {
        final Receipt earlier = shopReceipt(file(1)).create();

        assertThat(detector.detect(shopReceipt(file(2)).lineItems(List.of(line("450"), line("700"))).create(),
                List.of(earlier)).status()).isEqualTo(ReceiptDuplicateStatus.SUSPECTED);
        assertThat(detector.detect(shopReceipt(file(2)).lineItems(List.of(line("500"), line("650"))).create(),
                List.of(earlier)).status()).isEqualTo(ReceiptDuplicateStatus.UNIQUE);
        assertThat(detector.detect(shopReceipt(file(2))
                        .lineItems(List.of(line("700"), line("450"), line("0"))).create(),
                List.of(earlier)).status()).isEqualTo(ReceiptDuplicateStatus.UNIQUE);
    }

    @Test
    void lineItemsWithoutPrintedTotalsOrMissingOnOneSideDoNotRuleOutAMatch() {
        final Receipt earlier = shopReceipt(file(1)).create();
        final ReceiptLineItem unpriced = ReceiptLineItem.of("BREAD", null, null, null, null);

        assertThat(detector.detect(shopReceipt(file(2)).lineItems(List.of()).create(), List.of(earlier)).status())
                .isEqualTo(ReceiptDuplicateStatus.SUSPECTED);
        assertThat(detector.detect(shopReceipt(file(2)).lineItems(List.of(line("700"), unpriced)).create(),
                List.of(earlier)).status()).isEqualTo(ReceiptDuplicateStatus.SUSPECTED);
    }

    @Test
    void aReceiptMissingMerchantDateCurrencyOrTotalIsNeverSuspected() {
        final Receipt earlier = shopReceipt(file(1)).create();

        assertThat(detector.detect(shopReceipt(file(2)).merchantName(" .- ").create(), List.of(earlier)).status())
                .isEqualTo(ReceiptDuplicateStatus.UNIQUE);
        assertThat(detector.detect(shopReceipt(file(2)).purchaseDate(null).create(), List.of(earlier)).status())
                .isEqualTo(ReceiptDuplicateStatus.UNIQUE);
        assertThat(detector.detect(shopReceipt(file(2)).currency(null).create(), List.of(earlier)).status())
                .isEqualTo(ReceiptDuplicateStatus.UNIQUE);
        assertThat(detector.detect(shopReceipt(file(2)).total(null).create(), List.of(earlier)).status())
                .isEqualTo(ReceiptDuplicateStatus.UNIQUE);
        assertThat(detector.detect(shopReceipt(file(2)).create(),
                List.of(shopReceipt(file(1)).merchantName(null).create())).status())
                .isEqualTo(ReceiptDuplicateStatus.UNIQUE);
    }

    @Test
    void suspectedDuplicateRefersToTheEarliestMatchThatIsNotAConfirmedCopy() {
        final Receipt original = shopReceipt(file(1)).create();
        final Receipt copy = shopReceipt(file(1)).duplicateStatus(ReceiptDuplicateStatus.CONFIRMED)
                .duplicateOf(original.id()).create();
        final Receipt secondPhoto = shopReceipt(file(2)).duplicateStatus(ReceiptDuplicateStatus.SUSPECTED)
                .duplicateOf(original.id()).create();

        assertThat(detector.detect(shopReceipt(file(3)).create(), List.of(copy, original, secondPhoto)))
                .isEqualTo(ReceiptDuplication.suspectedDuplicateOf(original.id()));
    }

    @Test
    void theReceiptItselfAndOtherKnowledgeBasesAreIgnored() {
        final Receipt receipt = shopReceipt(file(1)).create();
        final Receipt sameDocument = shopReceipt(file(1)).documentId(receipt.documentId()).create();
        final Receipt otherKnowledgeBase = shopReceipt(file(1)).knowledgeBaseId(KnowledgeBaseId.generate()).create();

        assertThat(detector.detect(receipt, List.of(receipt, sameDocument, otherKnowledgeBase)))
                .isEqualTo(ReceiptDuplication.unique());
    }

    @Test
    void aReceiptStoredBeforeDuplicateDetectionTakesPartInDataMatchingOnly() {
        final Receipt legacy = shopReceipt(ContentFingerprint.from("legacy:" + ReceiptId.generate().asText()))
                .duplicateStatus(ReceiptDuplicateStatus.PENDING).create();

        assertThat(detector.detect(shopReceipt(file(1)).create(), List.of(legacy)))
                .isEqualTo(ReceiptDuplication.suspectedDuplicateOf(legacy.id()));
    }

    /**
     * SHOP LTD, 17 Dec 2026 10:52, HUF, two lines 700 + 450 and a total of 1150. Each call is another document.
     */
    private ReceiptBuilder shopReceipt(final ContentFingerprint fingerprint) {
        return Receipt.empty().id(ReceiptId.generate()).documentId(DocumentId.generate())
                .knowledgeBaseId(knowledgeBaseId).contentFingerprint(fingerprint).merchantName("SHOP LTD")
                .purchaseDate(DAY).purchaseTime(LocalTime.of(10, 52)).currency(HUF)
                .lineItems(List.of(line("700"), line("450"))).total(new BigDecimal("1150"));
    }

    private static ContentFingerprint file(final int content) {
        return ContentFingerprint.of(new byte[]{(byte) content});
    }

    private static ReceiptLineItem line(final String lineTotal) {
        return ReceiptLineItem.of("ITEM", null, null, null, new BigDecimal(lineTotal));
    }
}
