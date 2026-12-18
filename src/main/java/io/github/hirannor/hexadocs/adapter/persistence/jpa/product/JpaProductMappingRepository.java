package io.github.hirannor.hexadocs.adapter.persistence.jpa.product;

import io.github.hirannor.hexadocs.adapter.persistence.jpa.product.mapping.ProductMappingEntityToDomainMapper;
import io.github.hirannor.hexadocs.domain.product.ProductMapping;
import io.github.hirannor.hexadocs.domain.product.ProductMappingKey;
import io.github.hirannor.hexadocs.domain.product.ProductMappingRepository;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * JPA implementation of the product mappings. {@code REQUIRED} propagation: {@link #saveIfAbsent(ProductMapping)}
 * joins the caller's result transaction, so a mapping commits or rolls back with the receipt it was created for.
 */
@Repository
@Transactional
class JpaProductMappingRepository implements ProductMappingRepository {

    private final ProductMappingSpringDataJpaRepository mappings;
    private final Function<ProductMappingEntity, ProductMapping> mapToDomain;

    JpaProductMappingRepository(final ProductMappingSpringDataJpaRepository mappings) {
        this.mappings = mappings;
        this.mapToDomain = new ProductMappingEntityToDomainMapper();
    }

    @Override
    public boolean saveIfAbsent(final ProductMapping mapping) {
        return mappings.insertIfAbsent(mapping.id().asText(), mapping.key().printedName(), mapping.key().merchant(),
                mapping.product().name(), mapping.product().category().value(), Instant.now()) == 1;
    }

    @Override
    public void saveOrReplace(final ProductMapping mapping) {
        mappings.upsert(mapping.id().asText(), mapping.key().printedName(), mapping.key().merchant(),
                mapping.product().name(), mapping.product().category().value(), Instant.now());
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ProductMapping> findByKey(final ProductMappingKey key) {
        final Optional<ProductMappingEntity> found = key.anyMerchant()
                ? mappings.findByPrintedNameKeyAndMerchantKeyIsNull(key.printedName())
                : mappings.findByPrintedNameKeyAndMerchantKey(key.printedName(), key.merchant());

        return found.map(mapToDomain);
    }

    /**
     * Queries once per merchant among the keys (and once for the keys for any merchant), so no {@code NULL} parameter
     * reaches a query.
     */
    @Override
    @Transactional(readOnly = true)
    public List<ProductMapping> findAllByKeys(final Collection<ProductMappingKey> keys) {
        final Map<Optional<String>, List<String>> namesByMerchant = keys.stream()
                .collect(Collectors.groupingBy(key -> Optional.ofNullable(key.merchant()),
                        Collectors.mapping(ProductMappingKey::printedName, Collectors.toList())));

        return namesByMerchant.entrySet().stream()
                .flatMap(entry -> entry.getKey()
                        .map(merchant -> mappings.findAllByMerchantKeyAndPrintedNameKeyIn(merchant, entry.getValue()))
                        .orElseGet(() -> mappings.findAllByMerchantKeyIsNullAndPrintedNameKeyIn(entry.getValue()))
                        .stream())
                .map(mapToDomain)
                .toList();
    }
}
