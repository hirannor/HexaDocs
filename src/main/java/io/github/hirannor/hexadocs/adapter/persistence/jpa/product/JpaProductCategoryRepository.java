package io.github.hirannor.hexadocs.adapter.persistence.jpa.product;

import io.github.hirannor.hexadocs.adapter.persistence.jpa.product.mapping.ProductCategoryEntityToDomainMapper;
import io.github.hirannor.hexadocs.domain.product.ProductCategory;
import io.github.hirannor.hexadocs.domain.product.ProductCategoryRepository;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.function.Function;

@Repository
@Transactional(readOnly = true)
class JpaProductCategoryRepository implements ProductCategoryRepository {

    private final ProductCategorySpringDataJpaRepository categories;
    private final Function<ProductCategoryEntity, ProductCategory> mapToDomain;

    JpaProductCategoryRepository(final ProductCategorySpringDataJpaRepository categories) {
        this.categories = categories;
        this.mapToDomain = new ProductCategoryEntityToDomainMapper();
    }

    @Override
    public List<ProductCategory> findAll() {
        return categories.findAllByOrderByCodeAsc().stream().map(mapToDomain).toList();
    }
}
