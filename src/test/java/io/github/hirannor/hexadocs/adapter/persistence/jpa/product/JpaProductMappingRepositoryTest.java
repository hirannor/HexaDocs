package io.github.hirannor.hexadocs.adapter.persistence.jpa.product;

import io.github.hirannor.hexadocs.domain.product.CreateProductMapping;
import io.github.hirannor.hexadocs.domain.product.NormalizedProduct;
import io.github.hirannor.hexadocs.domain.product.ProductCategoryCode;
import io.github.hirannor.hexadocs.domain.product.ProductMapping;
import io.github.hirannor.hexadocs.domain.product.ProductMappingKey;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class JpaProductMappingRepositoryTest {

    private static final ProductCategoryCode FOOD = ProductCategoryCode.of("FOOD");

    private ProductMappingSpringDataJpaRepository mappings;
    private JpaProductMappingRepository repository;

    @BeforeEach
    void setUp() {
        mappings = mock(ProductMappingSpringDataJpaRepository.class);
        repository = new JpaProductMappingRepository(mappings);
    }

    @Test
    void saveIfAbsentInsertsTheNormalizedKeyAndReportsWhetherARowWasInserted() {
        final ProductMapping mapping = mapping(ProductMappingKey.of("TEJ 1L", "SHOP"), "Milk");
        when(mappings.insertIfAbsent(anyString(), anyString(), any(), anyString(), anyString(), any(Instant.class)))
                .thenReturn(1, 0);

        assertThat(repository.saveIfAbsent(mapping)).isTrue();
        assertThat(repository.saveIfAbsent(mapping)).isFalse();
        verify(mappings, org.mockito.Mockito.times(2)).insertIfAbsent(eq(mapping.id().asText()), eq("tej 1l"),
                eq("shop"), eq("Milk"), eq("FOOD"), any(Instant.class));
    }

    @Test
    void saveOrReplaceUpsertsTheNormalizedKeyWithTheNewProductAndCategory() {
        final ProductMapping mapping = mapping(ProductMappingKey.of("TEJ 1L", "SHOP"), "Milk");

        repository.saveOrReplace(mapping);
        repository.saveOrReplace(mapping(ProductMappingKey.forAnyMerchant("TEJ 1L"), "Milk"));

        verify(mappings).upsert(eq(mapping.id().asText()), eq("tej 1l"), eq("shop"), eq("Milk"), eq("FOOD"),
                any(Instant.class));
        verify(mappings).upsert(anyString(), eq("tej 1l"), isNull(), eq("Milk"), eq("FOOD"), any(Instant.class));
        verify(mappings, never()).insertIfAbsent(anyString(), anyString(), any(), anyString(), anyString(),
                any(Instant.class));
    }

    @Test
    void mappingForAnyMerchantIsInsertedWithoutAMerchant() {
        repository.saveIfAbsent(mapping(ProductMappingKey.forAnyMerchant("MILK"), "Milk"));

        verify(mappings).insertIfAbsent(anyString(), eq("milk"), isNull(), eq("Milk"), eq("FOOD"),
                any(Instant.class));
    }

    @Test
    void findByKeyLooksUpExactlyThatKey() {
        when(mappings.findByPrintedNameKeyAndMerchantKey("milk", "shop")).thenReturn(Optional.of(entity("milk",
                "shop", "Milk")));

        assertThat(repository.findByKey(ProductMappingKey.of("MILK", "SHOP"))).map(ProductMapping::product)
                .contains(NormalizedProduct.of("Milk", FOOD));
        assertThat(repository.findByKey(ProductMappingKey.forAnyMerchant("MILK"))).isEmpty();
        verify(mappings).findByPrintedNameKeyAndMerchantKeyIsNull("milk");
    }

    @Test
    void findAllByKeysQueriesTheMerchantAndTheAnyMerchantKeysSeparately() {
        when(mappings.findAllByMerchantKeyAndPrintedNameKeyIn("shop", List.of("milk", "bread")))
                .thenReturn(List.of(entity("milk", "shop", "Milk")));
        when(mappings.findAllByMerchantKeyIsNullAndPrintedNameKeyIn(List.of("milk", "bread")))
                .thenReturn(List.of(entity("bread", null, "Bread")));

        final List<ProductMapping> found = repository.findAllByKeys(List.of(ProductMappingKey.of("MILK", "SHOP"),
                ProductMappingKey.forAnyMerchant("MILK"), ProductMappingKey.of("BREAD", "SHOP"),
                ProductMappingKey.forAnyMerchant("BREAD")));

        assertThat(found).extracting(ProductMapping::key).containsExactlyInAnyOrder(
                new ProductMappingKey("milk", "shop"), new ProductMappingKey("bread", null));
        verify(mappings, never()).findAllByMerchantKeyAndPrintedNameKeyIn(isNull(), any());
    }

    private static ProductMapping mapping(final ProductMappingKey key, final String product) {
        return ProductMapping.create(CreateProductMapping.issue(key, NormalizedProduct.of(product, FOOD)));
    }

    private static ProductMappingEntity entity(final String printedName, final String merchant,
                                               final String product) {
        final ProductMappingEntity entity = new ProductMappingEntity();
        entity.setId(5L);
        entity.setMappingId("6f1c2f43-38f5-4d2a-8f43-5d2f1c0b9a10");
        entity.setPrintedNameKey(printedName);
        entity.setMerchantKey(merchant);
        entity.setProductName(product);
        entity.setCategoryCode("FOOD");
        entity.setCreatedAt(Instant.parse("2026-12-18T00:00:00Z"));
        return entity;
    }
}
