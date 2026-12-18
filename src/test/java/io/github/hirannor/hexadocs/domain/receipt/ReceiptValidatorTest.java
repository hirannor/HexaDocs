package io.github.hirannor.hexadocs.domain.receipt;

import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Currency;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Every expected figure is worked out by hand in the comment of its test, not computed with the validator's formulas.
 */
class ReceiptValidatorTest {

    private static final ContentFingerprint FINGERPRINT = ContentFingerprint.of(new byte[]{1, 2, 3});

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 17);
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-17T12:00:00Z"), ZoneOffset.UTC);

    private final ReceiptValidator validator = new ReceiptValidator(new BigDecimal("0.01"), CLOCK);

    // --- required fields -------------------------------------------------------------------------------------

    @Test
    void consistentReceiptIsValid() {
        // 2 x 1.25 = 2.50 and 1 x 2.00 = 2.00; 2.50 + 2.00 = 4.50
        final ReceiptValidation result = validate(receipt(
                List.of(line("MILK", "2", "1.25", null, "2.50"), line("BREAD", "1", "2.00", null, "2.00")),
                List.of(), List.of(), "4.50"));

        assertThat(result.status()).isEqualTo(ReceiptValidationStatus.VALID);
        assertThat(result.findings()).isEmpty();
    }

    @Test
    void missingRequiredFieldsAreReportedOnePerField() {
        final Receipt receipt = Receipt.create(CreateReceipt.issue(DocumentId.generate(), KnowledgeBaseId.generate(),
                FINGERPRINT,
                null, null, null, null, List.of(line("BREAD", null, null, null, "1.99")), List.of(), List.of(),
                null));

        final ReceiptValidation result = validator.validate(receipt);

        assertThat(result.status()).isEqualTo(ReceiptValidationStatus.NEEDS_REVIEW);
        assertThat(result.findings()).extracting(ReceiptValidationFinding::code).containsExactly(
                ReceiptValidationCode.MISSING_MERCHANT, ReceiptValidationCode.MISSING_PURCHASE_DATE,
                ReceiptValidationCode.MISSING_CURRENCY, ReceiptValidationCode.MISSING_TOTAL);
        assertThat(result.findings()).allSatisfy(finding -> assertThat(finding.lineNumber()).isNull());
    }

    @Test
    void missingPurchaseDateMessageCoversAnAmbiguousDate() {
        final Receipt receipt = receiptOf("SHOP", null, List.of(), List.of(), List.of(), "10.00");

        assertThat(validator.validate(receipt).findings()).singleElement().satisfies(finding -> {
            assertThat(finding.code()).isEqualTo(ReceiptValidationCode.MISSING_PURCHASE_DATE);
            assertThat(finding.message()).isEqualTo("The purchase date is not printed or can't be read unambiguously");
        });
    }

    @Test
    void blankMerchantCountsAsMissing() {
        final Receipt receipt = receiptOf("  ", TODAY, List.of(), List.of(), List.of(), "10.00");

        assertThat(validator.validate(receipt).findings()).extracting(ReceiptValidationFinding::code)
                .containsExactly(ReceiptValidationCode.MISSING_MERCHANT);
    }

    @Test
    void missingTotalDoesNotAlsoReportAMismatch() {
        final Receipt receipt = receiptOf("SHOP", TODAY, List.of(line("MILK", "2", "1.25", null, "2.50")),
                List.of(), List.of(), null);

        assertThat(validator.validate(receipt).findings()).extracting(ReceiptValidationFinding::code)
                .containsExactly(ReceiptValidationCode.MISSING_TOTAL);
    }

    // --- plausibility ----------------------------------------------------------------------------------------

    @Test
    void purchaseDateTodayIsValidAndTomorrowIsNot() {
        final List<ReceiptLineItem> lines = List.of(line("MILK", "1", "2.50", null, "2.50"));

        assertThat(validator.validate(receiptOf("SHOP", TODAY, lines, List.of(), List.of(), "2.50")).status())
                .isEqualTo(ReceiptValidationStatus.VALID);

        final ReceiptValidation future = validator.validate(
                receiptOf("SHOP", TODAY.plusDays(1), lines, List.of(), List.of(), "2.50"));

        assertThat(future.findings()).extracting(ReceiptValidationFinding::code)
                .containsExactly(ReceiptValidationCode.PURCHASE_DATE_IN_FUTURE);
        assertThat(future.findings().getFirst().message()).contains("2026-12-18").contains("2026-12-17");
    }

    @Test
    void negativeAmountsOfARefundAreValid() {
        // 1 returned item: -1 x 2.00 = -2.00; the total refunded is -2.00
        final ReceiptValidation result = validate(receipt(List.of(line("MILK", "-1", "2.00", null, "-2.00")),
                List.of(), List.of(), "-2.00"));

        assertThat(result.status()).isEqualTo(ReceiptValidationStatus.VALID);
    }

    // --- line check ------------------------------------------------------------------------------------------

    @Test
    void lineTotalWithinTheToleranceOfQuantityTimesUnitPriceIsValid() {
        // 0.345 x 1.99 = 0.68655, printed 0.69: difference 0.00345 <= 0.01
        final ReceiptValidation result = validate(receipt(List.of(line("CHEESE", "0.345", "1.99", null, "0.69")),
                List.of(), List.of(), "0.69"));

        assertThat(result.status()).isEqualTo(ReceiptValidationStatus.VALID);
    }

    @Test
    void lineTotalBeyondTheToleranceNamesTheLine() {
        // 0.345 x 1.99 = 0.68655, printed 0.71: difference 0.02345 > 0.01. The total matches the printed line total.
        final ReceiptValidation result = validate(receipt(
                List.of(line("BREAD", "1", "1.00", null, "1.00"), line("CHEESE", "0.345", "1.99", null, "0.71")),
                List.of(), List.of(), "1.71"));

        assertThat(result.status()).isEqualTo(ReceiptValidationStatus.NEEDS_REVIEW);
        assertThat(result.findings()).hasSize(1);
        assertThat(result.findings().getFirst().code()).isEqualTo(ReceiptValidationCode.LINE_TOTAL_MISMATCH);
        assertThat(result.findings().getFirst().lineNumber()).isEqualTo(2);
        assertThat(result.findings().getFirst().message()).contains("0.71").contains("0.68655");
    }

    @Test
    void ocrErrorInTheUnitPriceIsReportedAsALineMismatchOnly() {
        // 2 x 1.52 = 3.04, but the line total 2.50 and the receipt total 2.50 agree with each other
        final ReceiptValidation result = validate(receipt(List.of(line("MILK", "2", "1.52", null, "2.50")),
                List.of(), List.of(), "2.50"));

        assertThat(result.findings()).extracting(ReceiptValidationFinding::code)
                .containsExactly(ReceiptValidationCode.LINE_TOTAL_MISMATCH);
    }

    @Test
    void lineWithoutQuantityOrUnitPriceCannotBeCheckedAndIsNotAFinding() {
        final ReceiptValidation result = validate(receipt(List.of(line("BREAD", null, null, null, "1.99")),
                List.of(), List.of(), "1.99"));

        assertThat(result.status()).isEqualTo(ReceiptValidationStatus.VALID);
    }

    @Test
    void lineWithoutLineTotalIsReportedAndTheReceiptIsNotReconciled() {
        // The total 99.00 is unrelated to the one printed line, but a missing line total is not treated as zero
        final ReceiptValidation result = validate(receipt(
                List.of(line("MILK", "1", "2.50", null, "2.50"), line("BREAD", "1", "2.00", null, null)),
                List.of(), List.of(), "99.00"));

        assertThat(result.findings()).extracting(ReceiptValidationFinding::code)
                .containsExactly(ReceiptValidationCode.LINE_TOTAL_MISSING);
        assertThat(result.findings().getFirst().lineNumber()).isEqualTo(2);
    }

    // --- receipt check ---------------------------------------------------------------------------------------

    @Test
    void mismatchedTotalIsReportedWithBothFigures() {
        // 2.50 + 2.00 = 4.50, printed 5.00
        final ReceiptValidation result = validate(receipt(
                List.of(line("MILK", "2", "1.25", null, "2.50"), line("BREAD", "1", "2.00", null, "2.00")),
                List.of(), List.of(), "5.00"));

        assertThat(result.status()).isEqualTo(ReceiptValidationStatus.NEEDS_REVIEW);
        assertThat(result.findings()).hasSize(1);
        assertThat(result.findings().getFirst().code()).isEqualTo(ReceiptValidationCode.TOTAL_MISMATCH);
        assertThat(result.findings().getFirst().lineNumber()).isNull();
        assertThat(result.findings().getFirst().message()).contains("5.00").contains("4.50");
    }

    @Test
    void totalWithinTheToleranceIsValidAndBeyondItIsNot() {
        final List<ReceiptLineItem> lines = List.of(line("MILK", "1", "10.00", null, "10.00"));

        // Lines sum to 10.00: 10.01 is exactly at the tolerance, 10.02 beyond it
        assertThat(validate(receipt(lines, List.of(), List.of(), "10.01")).status())
                .isEqualTo(ReceiptValidationStatus.VALID);
        assertThat(validate(receipt(lines, List.of(), List.of(), "10.02")).findings())
                .extracting(ReceiptValidationFinding::code).containsExactly(ReceiptValidationCode.TOTAL_MISMATCH);
    }

    @Test
    void zeroToleranceRequiresExactFigures() {
        final ReceiptValidator exact = new ReceiptValidator(BigDecimal.ZERO, CLOCK);
        final List<ReceiptLineItem> lines = List.of(line("MILK", "1", "10.00", null, "10.00"));

        assertThat(exact.validate(receipt(lines, List.of(), List.of(), "10.00")).status())
                .isEqualTo(ReceiptValidationStatus.VALID);
        assertThat(exact.validate(receipt(lines, List.of(), List.of(), "10.01")).status())
                .isEqualTo(ReceiptValidationStatus.NEEDS_REVIEW);
    }

    @Test
    void toleranceIsAnAbsoluteAmountWhateverTheCurrency() {
        // The same absolute 0.01 applies to a currency without decimals: 1150 vs 1150.01 passes, 1151 does not
        final Receipt within = receiptOf("SHOP", TODAY, List.of(line("MILK", "1", "1150", null, "1150")),
                List.of(), List.of(), "1150.01", "HUF");
        final Receipt beyond = receiptOf("SHOP", TODAY, List.of(line("MILK", "1", "1150", null, "1150")),
                List.of(), List.of(), "1151", "HUF");

        assertThat(validator.validate(within).status()).isEqualTo(ReceiptValidationStatus.VALID);
        assertThat(validator.validate(beyond).status()).isEqualTo(ReceiptValidationStatus.NEEDS_REVIEW);
    }

    @Test
    void adjustmentsAreAddedWithTheirPrintedSign() {
        // 2.00 + deposit 0.10 - rounding 0.02 = 2.08
        final ReceiptValidation result = validate(receipt(List.of(line("WATER", "1", "2.00", null, "2.00")),
                List.of(ReceiptAdjustment.of("DEPOSIT", new BigDecimal("0.10")),
                        ReceiptAdjustment.of("ROUNDING", new BigDecimal("-0.02"))), List.of(), "2.08"));

        assertThat(result.status()).isEqualTo(ReceiptValidationStatus.VALID);
    }

    @Test
    void receiptLevelDiscountAndIncludedTaxThatReconcileAreValid() {
        // 2 x 5.00 = 10.00 and 1 x 5.00 = 5.00: 15.00; coupon -1.50: 13.50. The printed VAT is inside the prices.
        final ReceiptValidation result = validate(receipt(
                List.of(line("A", "2", "5.00", null, "10.00"), line("B", "1", "5.00", null, "5.00")),
                List.of(ReceiptAdjustment.of("COUPON", new BigDecimal("-1.50"))),
                List.of(ReceiptTax.of("VAT", new BigDecimal("27"), new BigDecimal("2.87"))), "13.50"));

        assertThat(result.status()).isEqualTo(ReceiptValidationStatus.VALID);
    }

    @Test
    void receiptLevelDiscountAndTaxAddedOnTopThatReconcileAreValid() {
        // 15.00 - 1.50 = 13.50; the tax 2.87 is added on top: 16.37
        final ReceiptValidation result = validate(receipt(
                List.of(line("A", "2", "5.00", null, "10.00"), line("B", "1", "5.00", null, "5.00")),
                List.of(ReceiptAdjustment.of("COUPON", new BigDecimal("-1.50"))),
                List.of(ReceiptTax.of("VAT", new BigDecimal("27"), new BigDecimal("2.87"))), "16.37"));

        assertThat(result.status()).isEqualTo(ReceiptValidationStatus.VALID);
    }

    @Test
    void totalFittingNeitherTaxReadingReportsBothExpectedFigures() {
        // 10.00 - 1.00 = 9.00 included, 9.00 + 2.00 = 11.00 on top; printed 10.00 fits neither
        final ReceiptValidation result = validate(receipt(List.of(line("A", "1", "10.00", null, "10.00")),
                List.of(ReceiptAdjustment.of("COUPON", new BigDecimal("-1.00"))),
                List.of(ReceiptTax.of("VAT", new BigDecimal("27"), new BigDecimal("2.00"))), "10.00"));

        assertThat(result.findings()).extracting(ReceiptValidationFinding::code)
                .containsExactly(ReceiptValidationCode.TOTAL_MISMATCH);
        assertThat(result.findings().getFirst().message()).contains("9.00").contains("11.00");
    }

    @Test
    void taxesAreNotIncludedForSomeAndAddedOnTopForOthers() {
        // Lines 20.00. Tax A 2.00 on top and tax B 3.00 included would give 22.00, but one reading must hold for
        // all taxes: the coherent totals are 20.00 and 25.00
        final ReceiptValidation result = validate(receipt(List.of(line("A", "1", "20.00", null, "20.00")),
                List.of(), List.of(ReceiptTax.of("A", null, new BigDecimal("2.00")),
                        ReceiptTax.of("B", null, new BigDecimal("3.00"))), "22.00"));

        assertThat(result.findings()).extracting(ReceiptValidationFinding::code)
                .containsExactly(ReceiptValidationCode.TOTAL_MISMATCH);
    }

    @Test
    void receiptWithoutLineItemsIsNotReconciled() {
        // Nothing to sum: a non-itemized receipt and one whose items were not extracted look the same
        final ReceiptValidation result = validate(receipt(List.of(), List.of(), List.of(), "100.00"));

        assertThat(result.status()).isEqualTo(ReceiptValidationStatus.VALID);
    }

    // --- line discounts --------------------------------------------------------------------------------------

    @Test
    void lineTotalsNetOfTheLineDiscountsAreValid() {
        // 2 x 3.00 = 6.00 less the discount 0.50 = 5.50, printed as the line total; total 5.50
        final ReceiptValidation result = validate(receipt(List.of(line("TEA", "2", "3.00", "-0.50", "5.50")),
                List.of(), List.of(), "5.50"));

        assertThat(result.status()).isEqualTo(ReceiptValidationStatus.VALID);
    }

    @Test
    void lineTotalsBeforeTheLineDiscountsAreValidWhenTheDiscountIsSubtractedFromTheTotal() {
        // 1 x 4.50 = 4.50 is the printed line total, the discount 0.50 is printed below it: 4.50 - 0.50 = 4.00
        final ReceiptValidation result = validate(receipt(List.of(line("CHEESE", "1", "4.50", "-0.50", "4.50")),
                List.of(), List.of(), "4.00"));

        assertThat(result.status()).isEqualTo(ReceiptValidationStatus.VALID);
    }

    @Test
    void discountPrintedWithoutASignReducesTheAmountToo() {
        final ReceiptValidation net = validate(receipt(List.of(line("TEA", "2", "3.00", "0.50", "5.50")),
                List.of(), List.of(), "5.50"));
        final ReceiptValidation gross = validate(receipt(List.of(line("CHEESE", "1", "4.50", "0.50", "4.50")),
                List.of(), List.of(), "4.00"));

        assertThat(net.status()).isEqualTo(ReceiptValidationStatus.VALID);
        assertThat(gross.status()).isEqualTo(ReceiptValidationStatus.VALID);
    }

    @Test
    void discountsAreNotReadNetForOneLineAndGrossForAnother() {
        // Line 1 is net (2 x 3.00 - 0.50 = 5.50), line 2 is gross (1 x 4.50, 0.50 below it). Mixing the readings
        // gives 5.50 + (4.50 - 0.50) = 9.50, but no single reading explains both lines or the total:
        // all net: 5.50 + 4.50 = 10.00; all gross: (5.50 - 0.50) + (4.50 - 0.50) = 9.00
        final ReceiptValidation result = validate(receipt(
                List.of(line("TEA", "2", "3.00", "-0.50", "5.50"), line("CHEESE", "1", "4.50", "-0.50", "4.50")),
                List.of(), List.of(), "9.50"));

        assertThat(result.status()).isEqualTo(ReceiptValidationStatus.NEEDS_REVIEW);
        assertThat(result.findings()).extracting(ReceiptValidationFinding::code)
                .contains(ReceiptValidationCode.LINE_TOTAL_MISMATCH, ReceiptValidationCode.TOTAL_MISMATCH);
    }

    // --- the validator itself --------------------------------------------------------------------------------

    @Test
    void negativeToleranceIsRejected() {
        assertThatThrownBy(() -> new ReceiptValidator(new BigDecimal("-0.01"), CLOCK))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("negative");
    }

    @Test
    void validatingDoesNotChangeAnyPrintedValue() {
        final Receipt receipt = receipt(List.of(line("MILK", "2", "1.52", null, "2.50")), List.of(), List.of(),
                "9.99");
        final List<ReceiptLineItem> lines = receipt.lineItems();

        validator.validate(receipt);

        assertThat(receipt.lineItems()).isEqualTo(lines);
        assertThat(receipt.total()).isEqualTo(new BigDecimal("9.99"));
        assertThat(receipt.validationStatus()).isEqualTo(ReceiptValidationStatus.PENDING);
    }

    // --- helpers ---------------------------------------------------------------------------------------------

    private ReceiptValidation validate(final Receipt receipt) {
        return validator.validate(receipt);
    }

    private static Receipt receipt(final List<ReceiptLineItem> lines, final List<ReceiptAdjustment> adjustments,
                                   final List<ReceiptTax> taxes, final String total) {
        return receiptOf("SHOP LTD", TODAY, lines, adjustments, taxes, total);
    }

    private static Receipt receiptOf(final String merchant, final LocalDate date, final List<ReceiptLineItem> lines,
                                     final List<ReceiptAdjustment> adjustments, final List<ReceiptTax> taxes,
                                     final String total) {
        return receiptOf(merchant, date, lines, adjustments, taxes, total, "EUR");
    }

    private static Receipt receiptOf(final String merchant, final LocalDate date, final List<ReceiptLineItem> lines,
                                     final List<ReceiptAdjustment> adjustments, final List<ReceiptTax> taxes,
                                     final String total, final String currency) {
        return Receipt.create(CreateReceipt.issue(DocumentId.generate(), KnowledgeBaseId.generate(), FINGERPRINT,
                merchant, date,
                null, Currency.getInstance(currency), lines, adjustments, taxes,
                total == null ? null : new BigDecimal(total)));
    }

    private static ReceiptLineItem line(final String description, final String quantity, final String unitPrice,
                                        final String discount, final String lineTotal) {
        return ReceiptLineItem.of(description, amount(quantity), amount(unitPrice), amount(discount),
                amount(lineTotal));
    }

    private static BigDecimal amount(final String value) {
        return value == null ? null : new BigDecimal(value);
    }
}
