package io.github.hirannor.hexadocs.adapter.web.rest.receipt;

import io.github.hirannor.hexadocs.adapter.web.rest.receipt.ReceiptResponse.Adjustment;
import io.github.hirannor.hexadocs.adapter.web.rest.receipt.ReceiptResponse.Finding;
import io.github.hirannor.hexadocs.adapter.web.rest.receipt.ReceiptResponse.LineItem;
import io.github.hirannor.hexadocs.adapter.web.rest.receipt.ReceiptResponse.Tax;
import io.github.hirannor.hexadocs.domain.receipt.Receipt;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptId;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptLineItem;

import java.util.Currency;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.IntStream;

/**
 * Maps a receipt to its detailed response. Line items are numbered from 1 in receipt order, the number the category
 * endpoint takes.
 */
class ReceiptToResponseMapper implements Function<Receipt, ReceiptResponse> {

    @Override
    public ReceiptResponse apply(final Receipt receipt) {
        if (receipt == null) return null;

        final List<ReceiptLineItem> items = receipt.lineItems();

        return new ReceiptResponse(receipt.id().asText(), receipt.documentId().asText(),
                receipt.knowledgeBaseId().asText(), receipt.merchantName(), receipt.purchaseDate(),
                receipt.purchaseTime(), Optional.ofNullable(receipt.currency()).map(Currency::getCurrencyCode)
                .orElse(null), receipt.total(),
                IntStream.range(0, items.size()).mapToObj(index -> lineItem(index + 1, items.get(index))).toList(),
                receipt.adjustments().stream().map(adjustment -> new Adjustment(adjustment.description(),
                        adjustment.amount())).toList(),
                receipt.taxes().stream().map(tax -> new Tax(tax.label(), tax.rate(), tax.amount())).toList(),
                receipt.validationStatus().name(),
                receipt.validationFindings().stream().map(finding -> new Finding(finding.code().name(),
                        finding.lineNumber(), finding.message())).toList(),
                receipt.duplicateStatus().name(),
                Optional.ofNullable(receipt.duplicateOf()).map(ReceiptId::asText).orElse(null), receipt.reviewed(),
                receipt.reviewedAt());
    }

    private static LineItem lineItem(final int lineNumber, final ReceiptLineItem item) {
        return new LineItem(lineNumber, item.description(), item.quantity(), item.unitPrice(), item.discount(),
                item.lineTotal(), item.normalized() ? item.product().name() : null,
                item.normalized() ? item.product().category().value() : null);
    }
}
