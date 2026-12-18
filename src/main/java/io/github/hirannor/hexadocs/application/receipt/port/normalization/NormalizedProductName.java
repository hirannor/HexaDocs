package io.github.hirannor.hexadocs.application.receipt.port.normalization;

import io.github.hirannor.hexadocs.domain.product.ProductCategoryCode;

/**
 * The normalizer's result for one printed product name.
 *
 * @param printedName the printed name, exactly as it was passed to the normalizer
 * @param productName the normalized product name, never blank
 * @param category    the chosen category, or {@code null} if the normalizer named one outside the given set
 */
public record NormalizedProductName(String printedName, String productName, ProductCategoryCode category) {

    public NormalizedProductName {
        if (printedName == null || printedName.isBlank()) {
            throw new IllegalArgumentException("Printed product name can't be null or blank");
        }

        if (productName == null || productName.isBlank()) {
            throw new IllegalArgumentException("Normalized product name can't be null or blank");
        }
    }
}
