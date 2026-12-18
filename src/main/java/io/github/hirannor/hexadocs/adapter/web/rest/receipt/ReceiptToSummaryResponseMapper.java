package io.github.hirannor.hexadocs.adapter.web.rest.receipt;

import io.github.hirannor.hexadocs.domain.receipt.Receipt;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptId;

import java.util.Currency;
import java.util.Optional;
import java.util.function.Function;

class ReceiptToSummaryResponseMapper implements Function<Receipt, ReceiptSummaryResponse> {

    @Override
    public ReceiptSummaryResponse apply(final Receipt receipt) {
        if (receipt == null) return null;

        return new ReceiptSummaryResponse(receipt.id().asText(), receipt.documentId().asText(),
                receipt.knowledgeBaseId().asText(), receipt.merchantName(), receipt.purchaseDate(),
                Optional.ofNullable(receipt.currency()).map(Currency::getCurrencyCode).orElse(null),
                receipt.total(), receipt.validationStatus().name(), receipt.duplicateStatus().name(),
                Optional.ofNullable(receipt.duplicateOf()).map(ReceiptId::asText).orElse(null), receipt.reviewed(),
                receipt.reviewedAt());
    }
}
