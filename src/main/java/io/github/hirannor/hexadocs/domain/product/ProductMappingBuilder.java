package io.github.hirannor.hexadocs.domain.product;

public class ProductMappingBuilder {
    private ProductMappingId id;
    private ProductMappingKey key;
    private NormalizedProduct product;

    public ProductMappingBuilder id(final ProductMappingId id) {
        this.id = id;
        return this;
    }

    public ProductMappingBuilder key(final ProductMappingKey key) {
        this.key = key;
        return this;
    }

    public ProductMappingBuilder product(final NormalizedProduct product) {
        this.product = product;
        return this;
    }

    public ProductMapping create() {
        return new ProductMapping(id, key, product);
    }
}
