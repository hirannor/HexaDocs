package io.github.hirannor.hexadocs.domain.product;

import io.github.hirannor.hexadocs.infrastructure.aggregate.AggregateRoot;

import java.util.Objects;

/**
 * A reusable product classification: a printed product name, at one merchant or at any merchant
 * ({@link ProductMappingKey}), stands for a normalized product in a category. Mappings are global, shared by every
 * knowledge base, and there is at most one per key.
 */
public class ProductMapping extends AggregateRoot {

    private final ProductMappingId id;
    private final ProductMappingKey key;
    private final NormalizedProduct product;

    ProductMapping(final ProductMappingId id, final ProductMappingKey key, final NormalizedProduct product) {
        this.id = Objects.requireNonNull(id);
        this.key = Objects.requireNonNull(key);
        this.product = Objects.requireNonNull(product);
    }

    public static ProductMappingBuilder empty() {
        return new ProductMappingBuilder();
    }

    public static ProductMapping create(final CreateProductMapping command) {
        return new ProductMappingBuilder().id(ProductMappingId.generate()).key(command.key())
                .product(command.product()).create();
    }

    public ProductMappingId id() {
        return id;
    }

    public ProductMappingKey key() {
        return key;
    }

    public NormalizedProduct product() {
        return product;
    }
}
