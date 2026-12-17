package io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.mapping;

import io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt.ReceiptTaxEntity;
import io.github.hirannor.hexadocs.domain.receipt.Receipt;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptTax;

import java.util.List;
import java.util.function.Function;
import java.util.stream.IntStream;

/**
 * Maps a receipt's tax lines to rows numbered from 1 in receipt order.
 */
public class ReceiptToTaxEntitiesMapper implements Function<Receipt, List<ReceiptTaxEntity>> {

    @Override
    public List<ReceiptTaxEntity> apply(final Receipt receipt) {
        if (receipt == null) return List.of();

        final List<ReceiptTax> taxes = receipt.taxes();

        return IntStream.range(0, taxes.size()).mapToObj(index -> {
            final ReceiptTax tax = taxes.get(index);
            final ReceiptTaxEntity entity = new ReceiptTaxEntity();

            entity.setReceiptId(receipt.id().asText());
            entity.setLineNumber(index + 1);
            entity.setLabel(tax.label());
            entity.setRate(tax.rate());
            entity.setAmount(tax.amount());

            return entity;
        }).toList();
    }
}
