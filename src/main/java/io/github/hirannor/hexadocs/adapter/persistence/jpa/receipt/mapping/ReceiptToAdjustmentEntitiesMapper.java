package io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.mapping;

import io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.ReceiptAdjustmentEntity;
import io.github.hirannor.hexadocs.domain.receipt.Receipt;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptAdjustment;

import java.util.List;
import java.util.function.Function;
import java.util.stream.IntStream;

/**
 * Maps a receipt's adjustments to rows numbered from 1 in receipt order.
 */
public class ReceiptToAdjustmentEntitiesMapper implements Function<Receipt, List<ReceiptAdjustmentEntity>> {

    @Override
    public List<ReceiptAdjustmentEntity> apply(final Receipt receipt) {
        if (receipt == null) return List.of();

        final List<ReceiptAdjustment> adjustments = receipt.adjustments();

        return IntStream.range(0, adjustments.size()).mapToObj(index -> {
            final ReceiptAdjustment adjustment = adjustments.get(index);
            final ReceiptAdjustmentEntity entity = new ReceiptAdjustmentEntity();

            entity.setReceiptId(receipt.id().asText());
            entity.setLineNumber(index + 1);
            entity.setDescription(adjustment.description());
            entity.setAmount(adjustment.amount());

            return entity;
        }).toList();
    }
}
