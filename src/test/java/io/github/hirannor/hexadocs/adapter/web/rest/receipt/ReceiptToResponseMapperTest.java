package io.github.hirannor.hexadocs.adapter.web.rest.receipt;

import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;
import io.github.hirannor.hexadocs.domain.receipt.ContentFingerprint;
import io.github.hirannor.hexadocs.domain.receipt.CreateReceipt;
import io.github.hirannor.hexadocs.domain.receipt.Receipt;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptAdjustment;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptDuplicateStatus;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptId;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptLineItem;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptTax;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptValidationCode;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptValidationFinding;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptValidationStatus;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Currency;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ReceiptToResponseMapperTest {

    @Test
    void mapsEveryStoredValueAndNumbersTheLineItemsFromOne() {
        final ReceiptId originalId = ReceiptId.generate();
        final Instant reviewedAt = Instant.parse("2026-12-18T09:00:00Z");
        final Receipt receipt = Receipt.empty().id(ReceiptId.generate()).documentId(DocumentId.generate())
                .knowledgeBaseId(KnowledgeBaseId.generate()).contentFingerprint(ContentFingerprint.of(new byte[]{1}))
                .merchantName("SHOP LTD").purchaseDate(LocalDate.of(2026, 12, 17)).currency(Currency.getInstance("EUR"))
                .lineItems(List.of(ReceiptLineItem.of("MILK", null, null, null, new BigDecimal("2.50")),
                        ReceiptLineItem.of("BREAD", null, null, null, new BigDecimal("1.00"))))
                .adjustments(List.of(ReceiptAdjustment.of("COUPON", new BigDecimal("-0.50"))))
                .taxes(List.of(ReceiptTax.of("VAT", new BigDecimal("27"), new BigDecimal("0.74"))))
                .total(new BigDecimal("3.00")).validationStatus(ReceiptValidationStatus.NEEDS_REVIEW)
                .validationFindings(List.of(ReceiptValidationFinding.of(ReceiptValidationCode.TOTAL_MISMATCH, null,
                        "The total does not match")))
                .duplicateStatus(ReceiptDuplicateStatus.SUSPECTED).duplicateOf(originalId).reviewedAt(reviewedAt)
                .create();

        final ReceiptResponse response = new ReceiptToResponseMapper().apply(receipt);

        assertThat(response.id()).isEqualTo(receipt.id().asText());
        assertThat(response.currency()).isEqualTo("EUR");
        assertThat(response.lineItems()).extracting(ReceiptResponse.LineItem::lineNumber).containsExactly(1, 2);
        assertThat(response.lineItems()).extracting(ReceiptResponse.LineItem::productName).containsOnlyNulls();
        assertThat(response.lineItems()).extracting(ReceiptResponse.LineItem::categoryCode).containsOnlyNulls();
        assertThat(response.adjustments()).extracting(ReceiptResponse.Adjustment::amount)
                .containsExactly(new BigDecimal("-0.50"));
        assertThat(response.taxes()).extracting(ReceiptResponse.Tax::rate).containsExactly(new BigDecimal("27"));
        assertThat(response.validationStatus()).isEqualTo("NEEDS_REVIEW");
        assertThat(response.validationFindings()).extracting(ReceiptResponse.Finding::code)
                .containsExactly("TOTAL_MISMATCH");
        assertThat(response.duplicateStatus()).isEqualTo("SUSPECTED");
        assertThat(response.duplicateOf()).isEqualTo(originalId.asText());
        assertThat(response.reviewed()).isTrue();
        assertThat(response.reviewedAt()).isEqualTo(reviewedAt);
    }

    @Test
    void aReceiptWithoutOptionalValuesMapsThemToNull() {
        final Receipt receipt = Receipt.create(CreateReceipt.issue(DocumentId.generate(), KnowledgeBaseId.generate(),
                ContentFingerprint.of(new byte[]{2}), null, null, null, null, List.of(), List.of(), List.of(),
                new BigDecimal("5.00")));

        final ReceiptSummaryResponse summary = new ReceiptToSummaryResponseMapper().apply(receipt);

        assertThat(summary.merchantName()).isNull();
        assertThat(summary.currency()).isNull();
        assertThat(summary.duplicateOf()).isNull();
        assertThat(summary.reviewed()).isFalse();
        assertThat(summary.reviewedAt()).isNull();
        assertThat(summary.validationStatus()).isEqualTo("PENDING");
    }
}
