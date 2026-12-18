package io.github.hirannor.hexadocs.domain.product;

import java.util.Objects;

/**
 * What a printed product name stands for: a normalized product name and its category.
 *
 * @param name     the normalized product name
 * @param category the product's category
 */
public record NormalizedProduct(String name, ProductCategoryCode category) {

    public NormalizedProduct {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Normalized product name can't be null or blank");
        }

        name = name.strip();
        Objects.requireNonNull(category);
    }

    public static NormalizedProduct of(final String name, final ProductCategoryCode category) {
        return new NormalizedProduct(name, category);
    }
}
