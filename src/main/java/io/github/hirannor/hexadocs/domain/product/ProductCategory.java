package io.github.hirannor.hexadocs.domain.product;

import java.util.Objects;

/**
 * An entry of the product category reference data.
 *
 * @param code the category's code
 * @param name the category's display name
 */
public record ProductCategory(ProductCategoryCode code, String name) {

    public ProductCategory {
        Objects.requireNonNull(code);

        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Product category name can't be null or blank");
        }
    }

    public static ProductCategory of(final ProductCategoryCode code, final String name) {
        return new ProductCategory(code, name);
    }
}
