package io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.mapping;

import io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.ReceiptLineItemEntity;
import io.github.hirannor.hexadocs.domain.receipt.Receipt;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptLineItem;

import java.util.List;
import java.util.function.Function;
import java.util.stream.IntStream;

/**
 * Maps a receipt's line items to rows numbered from 1 in receipt order.
 */
public class ReceiptToLineItemEntitiesMapper implements Function<Receipt, List<ReceiptLineItemEntity>> {

    @Override
    public List<ReceiptLineItemEntity> apply(final Receipt receipt) {
        if (receipt == null) return List.of();

        final List<ReceiptLineItem> lineItems = receipt.lineItems();

        return IntStream.range(0, lineItems.size()).mapToObj(index -> {
            final ReceiptLineItem lineItem = lineItems.get(index);
            final ReceiptLineItemEntity entity = new ReceiptLineItemEntity();

            entity.setReceiptId(receipt.id().asText());
            entity.setLineNumber(index + 1);
            entity.setDescription(lineItem.description());
            entity.setQuantity(lineItem.quantity());
            entity.setUnitPrice(lineItem.unitPrice());
            entity.setDiscountAmount(lineItem.discount());
            entity.setLineTotal(lineItem.lineTotal());

            if (lineItem.normalized()) {
                entity.setProductName(lineItem.product().name());
                entity.setCategoryCode(lineItem.product().category().value());
            }

            return entity;
        }).toList();
    }
}
