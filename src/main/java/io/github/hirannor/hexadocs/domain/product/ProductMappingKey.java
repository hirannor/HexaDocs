package io.github.hirannor.hexadocs.domain.product;

import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * What a {@link ProductMapping} applies to: a printed product name, either at one merchant or at any merchant. Both
 * parts are kept in a normalized form, so that the same printed text matches regardless of letter case and spacing:
 * leading and trailing whitespace is removed, every run of whitespace becomes one space, and letters are lower-cased
 * with {@link Locale#ROOT}. Nothing else is changed: punctuation, digits and accents stay, and there is no fuzzy
 * matching or OCR correction.
 *
 * @param printedName the normalized printed product name
 * @param merchant    the normalized merchant name, or {@code null} for a mapping that applies at any merchant
 */
public record ProductMappingKey(String printedName, String merchant) {

    private static final Pattern WHITESPACE = Pattern.compile("(?U)\\s+");

    public ProductMappingKey {
        if (printedName == null || printedName.isBlank()) {
            throw new IllegalArgumentException("Printed product name can't be null or blank");
        }

        if (merchant != null && merchant.isBlank()) {
            throw new IllegalArgumentException("Merchant can't be blank; use null for any merchant");
        }

        if (!printedName.equals(normalize(printedName))
                || (merchant != null && !merchant.equals(normalize(merchant)))) {
            throw new IllegalArgumentException("Product mapping key must be normalized: " + printedName + " | "
                    + merchant);
        }
    }

    /**
     * The key of a printed name at a merchant. A {@code null} or blank merchant name gives the key for any merchant.
     *
     * @param printedName  the product name as printed
     * @param merchantName the merchant name as printed, or {@code null}
     */
    public static ProductMappingKey of(final String printedName, final String merchantName) {
        final String printed = printedName == null ? "" : normalize(printedName);

        if (printed.isEmpty()) {
            throw new IllegalArgumentException("Printed product name can't be null or blank");
        }

        final String merchant = merchantName == null ? "" : normalize(merchantName);

        return new ProductMappingKey(printed, merchant.isEmpty() ? null : merchant);
    }

    /**
     * The key of a printed name at any merchant.
     *
     * @param printedName the product name as printed
     */
    public static ProductMappingKey forAnyMerchant(final String printedName) {
        return of(printedName, null);
    }

    /**
     * Restores a stored key, whose parts are already normalized.
     */
    public static ProductMappingKey from(final String printedName, final String merchant) {
        return new ProductMappingKey(printedName, merchant);
    }

    /**
     * The key of the same printed name at any merchant.
     */
    public ProductMappingKey withoutMerchant() {
        return merchant == null ? this : new ProductMappingKey(printedName, null);
    }

    /**
     * Whether the key applies at any merchant.
     */
    public boolean anyMerchant() {
        return merchant == null;
    }

    private static String normalize(final String value) {
        return WHITESPACE.matcher(Objects.requireNonNull(value)).replaceAll(" ").strip().toLowerCase(Locale.ROOT);
    }
}
