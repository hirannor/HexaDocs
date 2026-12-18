package io.github.hirannor.hexadocs.application.receipt.port.normalization;

import io.github.hirannor.hexadocs.domain.product.ProductCategory;

import java.util.List;

/**
 * Normalizes printed product names from a receipt into product names and categories.
 */
public interface ProductNormalizer {

    /**
     * Normalizes each printed name to a product name and one of the given categories.
     *
     * @param merchantName the merchant name as printed on the receipt, or {@code null} if none is printed
     * @param printedNames the distinct printed product names to normalize, never empty
     * @param categories   the categories to choose from
     * @return exactly one result per printed name, in the order of {@code printedNames}. A result's category is
     * {@code null} when the normalizer named a category outside {@code categories}.
     * @throws RuntimeException if the normalizer cannot be reached, or its output is not exactly one valid entry per
     *                          printed name, so the caller can fail the stage
     */
    List<NormalizedProductName> normalize(final String merchantName, final List<String> printedNames,
                                          final List<ProductCategory> categories);
}
