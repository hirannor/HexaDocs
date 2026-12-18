package io.github.hirannor.hexadocs.adapter.ai.receipt;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Checks the model's purchase date against the receipt text, so that a date whose day and month order the receipt
 * leaves open is not stored as one silently chosen reading. Deterministic, and it looks only at what is printed:
 * never at the currency, the language or the merchant.
 * <p>
 * The printed form of the date is looked up in the text as a numeric date with the year last (day/month/year or
 * month/day/year, separated by {@code .}, {@code /} or {@code -}). If that form can be read both ways (both numbers
 * 1–12 and different), another numeric date in the text with the same separator and a number above 12 in the day or
 * month position settles the order, and the date is read in that order. Without such a date, or with dates that
 * contradict each other, the purchase date is {@code null}.
 * <p>
 * The date is kept as the model returned it when its printed form can't be found (a month name, an OCR error), when
 * the year is printed first, or when one printed form has only one reading.
 */
final class PurchaseDateOrderCheck {

    private static final Pattern YEAR_LAST = Pattern.compile(
            "(?<![\\d./-])(\\d{1,2})([./-])(\\d{1,2})\\2(\\d{4}|\\d{2})(?![\\d/-])");

    private static final Pattern YEAR_FIRST = Pattern.compile(
            "(?<!\\d)(\\d{4})([./-]) ?(\\d{1,2})\\2 ?(\\d{1,2})(?!\\d)");

    /**
     * @param extracted the purchase date the model returned, or {@code null}
     * @param text      the receipt text the model read
     * @return the purchase date to store: {@code extracted}, its other reading when the receipt settles the order
     * that way, or {@code null} when the order is open
     */
    LocalDate apply(final LocalDate extracted, final String text) {
        if (extracted == null) {
            return null;
        }

        final List<PrintedDate> yearLast = yearLastDates(text);
        final List<PrintedDate> printedForms = yearLast.stream().filter(date -> date.matches(extracted)).toList();

        if (printedForms.isEmpty() || printedForms.stream().anyMatch(date -> !date.ambiguous())
                || printedInYearFirstForm(extracted, text)) {
            return extracted;
        }

        final PrintedDate printed = printedForms.getFirst();
        final Set<Order> orders = EnumSet.noneOf(Order.class);

        yearLast.stream().filter(date -> date.separator().equals(printed.separator()))
                .forEach(date -> date.order().ifPresent(orders::add));

        if (orders.size() != 1) {
            return null;
        }

        return orders.contains(Order.DAY_FIRST)
                ? LocalDate.of(extracted.getYear(), printed.second(), printed.first())
                : LocalDate.of(extracted.getYear(), printed.first(), printed.second());
    }

    private static List<PrintedDate> yearLastDates(final String text) {
        final List<PrintedDate> dates = new ArrayList<>();
        final Matcher matcher = YEAR_LAST.matcher(text);

        while (matcher.find()) {
            dates.add(new PrintedDate(Integer.parseInt(matcher.group(1)), Integer.parseInt(matcher.group(3)),
                    matcher.group(4), matcher.group(2)));
        }

        return dates;
    }

    private static boolean printedInYearFirstForm(final LocalDate extracted, final String text) {
        final Matcher matcher = YEAR_FIRST.matcher(text);

        while (matcher.find()) {
            try {
                if (LocalDate.of(Integer.parseInt(matcher.group(1)), Integer.parseInt(matcher.group(3)),
                        Integer.parseInt(matcher.group(4))).equals(extracted)) {
                    return true;
                }
            } catch (final DateTimeException e) {
                // Not a valid date, so not the printed form of the extracted one.
            }
        }

        return false;
    }

    private enum Order {
        DAY_FIRST,
        MONTH_FIRST
    }

    /**
     * A numeric date printed with the year last: its first and second number, its year as printed and its separator.
     */
    private record PrintedDate(int first, int second, String year, String separator) {

        boolean matches(final LocalDate date) {
            final boolean sameYear = year.length() == 4
                    ? Integer.parseInt(year) == date.getYear()
                    : Integer.parseInt(year) == date.getYear() % 100;

            return sameYear && (first == date.getDayOfMonth() && second == date.getMonthValue()
                    || first == date.getMonthValue() && second == date.getDayOfMonth());
        }

        boolean ambiguous() {
            return first >= 1 && first <= 12 && second >= 1 && second <= 12 && first != second;
        }

        Optional<Order> order() {
            if (first > 12 && first <= 31 && second >= 1 && second <= 12) {
                return Optional.of(Order.DAY_FIRST);
            }

            if (second > 12 && second <= 31 && first >= 1 && first <= 12) {
                return Optional.of(Order.MONTH_FIRST);
            }

            return Optional.empty();
        }
    }
}
