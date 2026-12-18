package io.github.hirannor.hexadocs.domain.product;

import java.util.UUID;

public record ProductMappingId(UUID uniqueComponent) {
    public ProductMappingId {
        if (uniqueComponent == null) throw new IllegalArgumentException("ProductMappingId can't be null");
    }

    public static ProductMappingId from(final String source) {
        if (source == null || source.isBlank()) {
            throw new IllegalArgumentException("ProductMappingId can't be null or empty");
        }

        return new ProductMappingId(UUID.fromString(source));
    }

    public static ProductMappingId generate() {
        return new ProductMappingId(UUID.randomUUID());
    }

    public String asText() {
        return this.uniqueComponent.toString();
    }
}
