package io.github.hirannor.hexadocs.adapter.persistence.jpa.product.mapping;

import io.github.hirannor.hexadocs.adapter.persistence.jpa.product.ProductCategoryEntity;
import io.github.hirannor.hexadocs.domain.product.ProductCategory;
import io.github.hirannor.hexadocs.domain.product.ProductCategoryCode;

import java.util.function.Function;

public class ProductCategoryEntityToDomainMapper implements Function<ProductCategoryEntity, ProductCategory> {

    @Override
    public ProductCategory apply(final ProductCategoryEntity entity) {
        if (entity == null) return null;

        return ProductCategory.of(ProductCategoryCode.of(entity.getCode()), entity.getName());
    }
}
