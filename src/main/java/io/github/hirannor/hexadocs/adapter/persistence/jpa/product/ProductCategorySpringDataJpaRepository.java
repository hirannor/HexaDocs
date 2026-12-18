package io.github.hirannor.hexadocs.adapter.persistence.jpa.product;

import org.springframework.data.repository.Repository;

import java.util.List;

public interface ProductCategorySpringDataJpaRepository extends Repository<ProductCategoryEntity, String> {

    List<ProductCategoryEntity> findAllByOrderByCodeAsc();
}
