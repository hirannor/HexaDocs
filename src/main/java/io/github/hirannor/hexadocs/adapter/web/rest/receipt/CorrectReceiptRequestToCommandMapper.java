package io.github.hirannor.hexadocs.adapter.web.rest.receipt;

import io.github.hirannor.hexadocs.application.receipt.usecase.SubmitReceiptCorrection;
import io.github.hirannor.hexadocs.application.receipt.usecase.SubmitReceiptCorrection.CorrectedLineItem;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptId;

import java.util.Currency;
import java.util.Optional;
import java.util.function.Function;

/**
 * Maps the request of one receipt to the correction command. A currency that is not an ISO 4217 code is an
 * {@link IllegalArgumentException}, which is a bad request.
 */
class CorrectReceiptRequestToCommandMapper implements Function<CorrectReceiptRequest, SubmitReceiptCorrection> {

    private final ReceiptId receiptId;

    CorrectReceiptRequestToCommandMapper(final ReceiptId receiptId) {
        this.receiptId = receiptId;
    }

    @Override
    public SubmitReceiptCorrection apply(final CorrectReceiptRequest request) {
        if (request == null) throw new IllegalArgumentException("Request body is required");

        return SubmitReceiptCorrection.issue(receiptId, request.getMerchantName(), request.getPurchaseDate(),
                request.getPurchaseTime(),
                Optional.ofNullable(request.getCurrency()).filter(code -> !code.isBlank())
                        .map(Currency::getInstance).orElse(null),
                request.getLineItems().stream()
                        .map(line -> new CorrectedLineItem(line.getDescription(), line.getQuantity(),
                                line.getUnitPrice(), line.getDiscount(), line.getLineTotal()))
                        .toList(),
                request.getTotal());
    }
}
