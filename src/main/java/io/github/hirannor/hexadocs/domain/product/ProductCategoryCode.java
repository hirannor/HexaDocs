package io.github.hirannor.hexadocs.domain.product;

import java.util.regex.Pattern;

/**
 * The code of a product category, for example {@code FOOD}. The category set itself is reference data
 * ({@link ProductCategoryRepository}); a code names one entry of it.
 *
 * @param value upper-case letters and underscores, at most 32 characters
 */
public record ProductCategoryCode(String value) {

    private static final Pattern FORMAT = Pattern.compile("[A-Z][A-Z_]{0,31}");

    /**
     * The category for products that fit no other category. It is part of the reference data, and a product whose
     * category could not be determined is filed under it.
     */
    public static final ProductCategoryCode OTHER = new ProductCategoryCode("OTHER");

    public ProductCategoryCode {
        if (value == null || !FORMAT.matcher(value).matches()) {
            throw new IllegalArgumentException("Product category code must be 1-32 upper-case letters or "
                    + "underscores, starting with a letter: " + value);
        }
    }

    public static ProductCategoryCode of(final String value) {
        return new ProductCategoryCode(value);
    }
}
