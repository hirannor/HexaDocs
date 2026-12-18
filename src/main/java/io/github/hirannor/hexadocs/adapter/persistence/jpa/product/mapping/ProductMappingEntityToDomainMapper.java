package io.github.hirannor.hexadocs.adapter.persistence.jpa.product.mapping;

import io.github.hirannor.hexadocs.adapter.persistence.jpa.product.ProductMappingEntity;
import io.github.hirannor.hexadocs.domain.product.NormalizedProduct;
import io.github.hirannor.hexadocs.domain.product.ProductCategoryCode;
import io.github.hirannor.hexadocs.domain.product.ProductMapping;
import io.github.hirannor.hexadocs.domain.product.ProductMappingId;
import io.github.hirannor.hexadocs.domain.product.ProductMappingKey;

import java.util.function.Function;

public class ProductMappingEntityToDomainMapper implements Function<ProductMappingEntity, ProductMapping> {

    @Override
    public ProductMapping apply(final ProductMappingEntity entity) {
        if (entity == null) return null;

        return ProductMapping.empty().id(ProductMappingId.from(entity.getMappingId()))
                .key(ProductMappingKey.from(entity.getPrintedNameKey(), entity.getMerchantKey()))
                .product(NormalizedProduct.of(entity.getProductName(),
                        ProductCategoryCode.of(entity.getCategoryCode())))
                .create();
    }
}
