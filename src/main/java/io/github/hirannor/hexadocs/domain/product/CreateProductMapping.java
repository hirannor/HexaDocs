package io.github.hirannor.hexadocs.domain.product;

import io.github.hirannor.hexadocs.infrastructure.aggregate.Command;
import io.github.hirannor.hexadocs.infrastructure.aggregate.CommandId;

public record CreateProductMapping(CommandId id, ProductMappingKey key, NormalizedProduct product) implements Command {

    public static CreateProductMapping issue(final ProductMappingKey key, final NormalizedProduct product) {
        return new CreateProductMapping(CommandId.generate(), key, product);
    }
}
