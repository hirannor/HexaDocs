package io.github.hirannor.hexadocs.domain.receipt;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * Decides with deterministic rules, never a model, whether a receipt repeats an earlier receipt of the same knowledge
 * base. The candidates are the earlier receipts, earliest stored first; the receipt itself and receipts of other
 * knowledge bases are ignored. The first rule that matches decides, and the original is the earliest matching
 * candidate:
 * <ol>
 *     <li><b>{@link ReceiptDuplicateStatus#CONFIRMED}:</b> a candidate has the same {@link ContentFingerprint}, so
 *     the file is identical, whatever data was extracted from it.</li>
 *     <li><b>{@link ReceiptDuplicateStatus#SUSPECTED}:</b> a candidate that is not itself a confirmed duplicate (its
 *     original is a candidate too) has matching receipt data:
 *     <ul>
 *         <li>both have a merchant, a purchase date, a currency and a total;</li>
 *         <li>the merchant names are equal after normalization (Unicode NFKC, lower case, letters and digits
 *         only, so {@code "LIDL Kft."} matches {@code "Lidl Kft"});</li>
 *         <li>the purchase date, the currency and the total are equal (amounts by value, so {@code 2.5} equals
 *         {@code 2.50});</li>
 *         <li>if both print a purchase time, the times are equal to the minute;</li>
 *         <li>if both list line items and every line of both has a printed line total, they have the same number of
 *         lines and the same line totals in any order. Otherwise the line items neither confirm nor rule out a
 *         match.</li>
 *     </ul></li>
 *     <li>Otherwise the receipt is {@link ReceiptDuplicateStatus#UNIQUE}.</li>
 * </ol>
 * Different totals, dates, currencies or merchants never match, so two purchases at the same shop on the same day
 * with different totals are not flagged.
 */
public final class ReceiptDuplicateDetector {

    /**
     * @param receipt    the receipt to check
     * @param candidates earlier receipts, earliest stored first; may include the receipt itself and receipts of
     *                   other knowledge bases, which are ignored
     */
    public ReceiptDuplication detect(final Receipt receipt, final Collection<Receipt> candidates) {
        Objects.requireNonNull(receipt, "Receipt to check can't be null");

        final List<Receipt> earlier = Objects.requireNonNull(candidates, "Duplicate candidates can't be null")
                .stream()
                .filter(candidate -> candidate.knowledgeBaseId().equals(receipt.knowledgeBaseId()))
                .filter(candidate -> !candidate.id().equals(receipt.id())
                        && !candidate.documentId().equals(receipt.documentId()))
                .toList();

        final Optional<Receipt> identical = first(earlier,
                candidate -> candidate.contentFingerprint().equals(receipt.contentFingerprint()));

        if (identical.isPresent()) {
            return ReceiptDuplication.confirmedDuplicateOf(identical.get().id());
        }

        return first(earlier, candidate -> candidate.duplicateStatus() != ReceiptDuplicateStatus.CONFIRMED
                && dataMatches(receipt, candidate))
                .map(candidate -> ReceiptDuplication.suspectedDuplicateOf(candidate.id()))
                .orElseGet(ReceiptDuplication::unique);
    }

    private static Optional<Receipt> first(final List<Receipt> candidates, final Predicate<Receipt> rule) {
        return candidates.stream().filter(rule).findFirst();
    }

    private static boolean dataMatches(final Receipt receipt, final Receipt candidate) {
        if (!comparable(receipt) || !comparable(candidate)) {
            return false;
        }

        return normalizedMerchant(receipt).equals(normalizedMerchant(candidate))
                && receipt.purchaseDate().equals(candidate.purchaseDate())
                && receipt.currency().equals(candidate.currency())
                && receipt.total().compareTo(candidate.total()) == 0
                && timesMatch(receipt.purchaseTime(), candidate.purchaseTime())
                && lineTotalsMatch(receipt.lineItems(), candidate.lineItems());
    }

    /**
     * Without these values a data match would rest on too little to flag anything.
     */
    private static boolean comparable(final Receipt receipt) {
        return receipt.merchantName() != null && !normalizedMerchant(receipt).isEmpty()
                && receipt.purchaseDate() != null && receipt.currency() != null && receipt.total() != null;
    }

    private static String normalizedMerchant(final Receipt receipt) {
        return Normalizer.normalize(receipt.merchantName(), Normalizer.Form.NFKC)
                .toLowerCase(Locale.ROOT)
                .codePoints()
                .filter(Character::isLetterOrDigit)
                .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append)
                .toString();
    }

    private static boolean timesMatch(final LocalTime time, final LocalTime other) {
        return time == null || other == null
                || time.truncatedTo(ChronoUnit.MINUTES).equals(other.truncatedTo(ChronoUnit.MINUTES));
    }

    private static boolean lineTotalsMatch(final List<ReceiptLineItem> lines, final List<ReceiptLineItem> other) {
        if (!fullyPriced(lines) || !fullyPriced(other)) {
            return true;
        }

        return sortedLineTotals(lines).equals(sortedLineTotals(other));
    }

    private static boolean fullyPriced(final List<ReceiptLineItem> lines) {
        return !lines.isEmpty() && lines.stream().allMatch(line -> line.lineTotal() != null);
    }

    /**
     * Stripped of trailing zeros, so equal amounts printed with different scales compare equal.
     */
    private static List<BigDecimal> sortedLineTotals(final List<ReceiptLineItem> lines) {
        return lines.stream().map(line -> line.lineTotal().stripTrailingZeros())
                .sorted(Comparator.naturalOrder())
                .toList();
    }
}
