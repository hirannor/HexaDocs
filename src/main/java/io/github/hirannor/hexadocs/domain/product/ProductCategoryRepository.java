package io.github.hirannor.hexadocs.domain.product;

import java.util.List;

/**
 * Loads the product category reference data. The set is maintained in the database and is read-only for the
 * application.
 */
public interface ProductCategoryRepository {

    /**
     * Finds every product category.
     *
     * @return the categories ordered by code, empty if the reference data is missing
     */
    List<ProductCategory> findAll();
}
