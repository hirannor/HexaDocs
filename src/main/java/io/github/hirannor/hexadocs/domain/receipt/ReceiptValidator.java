package io.github.hirannor.hexadocs.domain.receipt;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Checks the printed values of a {@link Receipt} with deterministic rules and exact decimal arithmetic. It never
 * changes a value and never calculates one to fill a gap: a missing value is a finding, not zero (except where
 * "nothing printed" has an obvious meaning, a missing line discount being no discount).
 * <p>
 * Rules:
 * <ul>
 *     <li><b>Required fields:</b> merchant (not blank), purchase date, currency and total are present
 *     ({@link ReceiptValidationCode#MISSING_MERCHANT} and its siblings). A printed date whose day and month order
 *     the receipt leaves open is extracted as missing, so it is reported as a missing purchase date.</li>
 *     <li><b>Plausibility:</b> the purchase date is not after today ({@link ReceiptValidationCode#PURCHASE_DATE_IN_FUTURE}).
 *     Negative amounts are legitimate (discounts, returns, refunds) and are never a finding on their own.</li>
 *     <li><b>Line check:</b> a line with quantity, unit price and line total must satisfy
 *     {@code quantity × unit price = line total}, less the line discount when the line totals are net of discounts
 *     ({@link ReceiptValidationCode#LINE_TOTAL_MISMATCH}). A line without a line total is a finding
 *     ({@link ReceiptValidationCode#LINE_TOTAL_MISSING}). A line without quantity or unit price can't be checked and
 *     is not a finding by itself.</li>
 *     <li><b>Receipt check:</b> the sum of the line amounts plus the adjustments (signs as printed) must equal the
 *     total, plus the taxes when they are added on top ({@link ReceiptValidationCode#TOTAL_MISMATCH}). It runs only
 *     when the total and every line total are printed and there is at least one line. A receipt without line items
 *     is not reconciled: the validator can't tell a receipt that is not itemized from one whose items were not
 *     extracted.</li>
 * </ul>
 * Two things are not visible on the receipt model, so each has two readings, and a receipt is {@code VALID} only if
 * one reading is coherent throughout: all line checks and the receipt check hold under the same reading of
 * <ol>
 *     <li>the discounts: the line totals are either <i>net</i> of the line discounts (a discounted line shows the
 *     amount to pay) or <i>gross</i> (the discount is printed below an undiscounted amount and is subtracted from
 *     it), the same for every line, and</li>
 *     <li>the taxes: they are either <i>included</i> in the line totals or <i>added on top</i> of them.</li>
 * </ol>
 * A line discount reduces the amount by its magnitude, whichever sign is printed. The tolerance is an absolute amount
 * in the receipt's currency units; it does not depend on the currency's decimal places.
 * <p>
 * Findings are reported under the reading that explains the most: the first reading with no line mismatch, otherwise
 * the one with the fewest, net before gross on a tie.
 */
public final class ReceiptValidator {

    private final BigDecimal tolerance;
    private final Clock clock;

    /**
     * @param tolerance the largest absolute difference, in currency units, still treated as rounding
     * @param clock     tells what day it is for the purchase date check
     * @throws IllegalArgumentException if the tolerance is negative
     */
    public ReceiptValidator(final BigDecimal tolerance, final Clock clock) {
        this.tolerance = Objects.requireNonNull(tolerance, "Receipt validation tolerance can't be null");
        this.clock = Objects.requireNonNull(clock, "Receipt validation clock can't be null");

        if (tolerance.signum() < 0) {
            throw new IllegalArgumentException("Receipt validation tolerance can't be negative: " + tolerance);
        }
    }

    public ReceiptValidation validate(final Receipt receipt) {
        final List<ReceiptValidationFinding> findings = new ArrayList<>();

        checkRequiredFields(receipt, findings);
        checkPurchaseDate(receipt, findings);
        checkAmounts(receipt, findings);

        return ReceiptValidation.of(findings);
    }

    private static void checkRequiredFields(final Receipt receipt, final List<ReceiptValidationFinding> findings) {
        if (receipt.merchantName() == null || receipt.merchantName().isBlank()) {
            findings.add(ReceiptValidationFinding.of(ReceiptValidationCode.MISSING_MERCHANT, null,
                    "The merchant name is not printed or blank"));
        }

        if (receipt.purchaseDate() == null) {
            findings.add(ReceiptValidationFinding.of(ReceiptValidationCode.MISSING_PURCHASE_DATE, null,
                    "The purchase date is not printed or can't be read unambiguously"));
        }

        if (receipt.currency() == null) {
            findings.add(ReceiptValidationFinding.of(ReceiptValidationCode.MISSING_CURRENCY, null,
                    "The currency is not printed"));
        }

        if (receipt.total() == null) {
            findings.add(ReceiptValidationFinding.of(ReceiptValidationCode.MISSING_TOTAL, null,
                    "The receipt total is not printed"));
        }
    }

    private void checkPurchaseDate(final Receipt receipt, final List<ReceiptValidationFinding> findings) {
        final LocalDate today = LocalDate.now(clock);

        if (receipt.purchaseDate() != null && receipt.purchaseDate().isAfter(today)) {
            findings.add(ReceiptValidationFinding.of(ReceiptValidationCode.PURCHASE_DATE_IN_FUTURE, null,
                    "The purchase date " + receipt.purchaseDate() + " is after today (" + today + ")"));
        }
    }

    private void checkAmounts(final Receipt receipt, final List<ReceiptValidationFinding> findings) {
        final List<ReceiptLineItem> lines = receipt.lineItems();
        boolean lineTotalMissing = false;

        for (int index = 0; index < lines.size(); index++) {
            if (lines.get(index).lineTotal() == null) {
                lineTotalMissing = true;
                findings.add(ReceiptValidationFinding.of(ReceiptValidationCode.LINE_TOTAL_MISSING, index + 1,
                        "Line " + (index + 1) + " has no printed line total"));
            }
        }

        final boolean reconcilable = receipt.total() != null && !lines.isEmpty() && !lineTotalMissing;

        if (reconcilable && Arrays.stream(DiscountReading.values())
                .anyMatch(reading -> lineMismatches(lines, reading).isEmpty()
                        && totalMatches(receipt, reading))) {
            return;
        }

        final DiscountReading reading = Arrays.stream(DiscountReading.values())
                .min(Comparator.comparingInt(candidate -> lineMismatches(lines, candidate).size()))
                .orElseThrow();

        lineMismatches(lines, reading).forEach(number -> findings.add(lineMismatchFinding(lines, number, reading)));

        if (reconcilable && !totalMatches(receipt, reading)) {
            findings.add(totalMismatchFinding(receipt, reading));
        }
    }

    /**
     * The 1-based numbers of the lines whose total does not match their quantity and unit price under the reading.
     */
    private List<Integer> lineMismatches(final List<ReceiptLineItem> lines, final DiscountReading reading) {
        final List<Integer> mismatches = new ArrayList<>();

        for (int index = 0; index < lines.size(); index++) {
            final ReceiptLineItem line = lines.get(index);

            final Optional<BigDecimal> expected = expectedLineTotal(line, reading);

            if (expected.isPresent() && !withinTolerance(line.lineTotal(), expected.get())) {
                mismatches.add(index + 1);
            }
        }

        return mismatches;
    }

    /**
     * The line total that quantity and unit price imply, or empty when the line can't be checked.
     */
    private static Optional<BigDecimal> expectedLineTotal(final ReceiptLineItem line,
                                                          final DiscountReading reading) {
        if (line.quantity() == null || line.unitPrice() == null || line.lineTotal() == null) {
            return Optional.empty();
        }

        final BigDecimal gross = line.quantity().multiply(line.unitPrice());

        return Optional.of(reading == DiscountReading.NET ? gross.subtract(discountOf(line)) : gross);
    }

    private boolean totalMatches(final Receipt receipt, final DiscountReading reading) {
        return withinTolerance(receipt.total(), expectedTotalWithTaxIncluded(receipt, reading))
                || withinTolerance(receipt.total(), expectedTotalWithTaxOnTop(receipt, reading));
    }

    private static BigDecimal expectedTotalWithTaxIncluded(final Receipt receipt, final DiscountReading reading) {
        final BigDecimal lines = receipt.lineItems().stream()
                .map(line -> reading == DiscountReading.NET
                        ? line.lineTotal() : line.lineTotal().subtract(discountOf(line)))
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        return receipt.adjustments().stream().map(ReceiptAdjustment::amount).reduce(lines, BigDecimal::add);
    }

    private static BigDecimal expectedTotalWithTaxOnTop(final Receipt receipt, final DiscountReading reading) {
        return receipt.taxes().stream().map(ReceiptTax::amount)
                .reduce(expectedTotalWithTaxIncluded(receipt, reading), BigDecimal::add);
    }

    /**
     * A line's discount as a reduction. Nothing printed means no discount; the printed sign is ignored, because
     * receipts print a discount both as {@code -0.50} and as {@code 0.50}.
     */
    private static BigDecimal discountOf(final ReceiptLineItem line) {
        return line.discount() == null ? BigDecimal.ZERO : line.discount().abs();
    }

    private boolean withinTolerance(final BigDecimal printed, final BigDecimal expected) {
        return printed.subtract(expected).abs().compareTo(tolerance) <= 0;
    }

    private static ReceiptValidationFinding lineMismatchFinding(final List<ReceiptLineItem> lines, final int number,
                                                                final DiscountReading reading) {
        final ReceiptLineItem line = lines.get(number - 1);
        final BigDecimal expected = expectedLineTotal(line, reading).orElseThrow();
        final boolean discounted = reading == DiscountReading.NET && discountOf(line).signum() != 0;

        return ReceiptValidationFinding.of(ReceiptValidationCode.LINE_TOTAL_MISMATCH, number,
                "Line " + number + ": the line total " + line.lineTotal().toPlainString()
                        + " does not match quantity " + line.quantity().toPlainString()
                        + " × unit price " + line.unitPrice().toPlainString()
                        + (discounted ? " less the discount " + discountOf(line).toPlainString() : "")
                        + " (expected " + expected.toPlainString() + ")");
    }

    private static ReceiptValidationFinding totalMismatchFinding(final Receipt receipt,
                                                                 final DiscountReading reading) {
        final BigDecimal included = expectedTotalWithTaxIncluded(receipt, reading);
        final String expected = receipt.taxes().isEmpty()
                ? included.toPlainString()
                : included.toPlainString() + " with the taxes included in the line totals or "
                + expectedTotalWithTaxOnTop(receipt, reading).toPlainString() + " with the taxes added on top";
        final boolean discounted = reading == DiscountReading.GROSS
                && receipt.lineItems().stream().anyMatch(line -> discountOf(line).signum() != 0);

        return ReceiptValidationFinding.of(ReceiptValidationCode.TOTAL_MISMATCH, null,
                "The total " + receipt.total().toPlainString()
                        + " does not match the line totals and adjustments (expected " + expected + ")"
                        + (discounted ? "; the line discounts were subtracted from the line totals" : ""));
    }

    /**
     * How the printed line totals relate to the line discounts, one reading for all lines of a receipt.
     */
    private enum DiscountReading {

        /** Line totals are already net of the line discounts. */
        NET,

        /** Line totals are before the line discounts, which are subtracted from them. */
        GROSS
    }
}
