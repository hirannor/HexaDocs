package io.github.hirannor.hexadocs.domain.receipt;

import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Currency;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ReceiptTest {

    private final DocumentId documentId = DocumentId.generate();
    private final KnowledgeBaseId knowledgeBaseId = KnowledgeBaseId.generate();

    @Test
    void createKeepsEveryPrintedValueAsGiven() {
        final ReceiptLineItem milk = ReceiptLineItem.of("MILK 1L", new BigDecimal("2"), new BigDecimal("1.25"),
                null, new BigDecimal("2.50"));

        final Receipt receipt = Receipt.create(CreateReceipt.issue(documentId, knowledgeBaseId, "SHOP LTD",
                LocalDate.of(2026, 12, 17), LocalTime.of(10, 52), Currency.getInstance("EUR"), List.of(milk),
                List.of(ReceiptAdjustment.of("COUPON", new BigDecimal("-0.50"))),
                List.of(ReceiptTax.of("VAT A", new BigDecimal("27"), new BigDecimal("0.43"))),
                new BigDecimal("2.00")));

        assertThat(receipt.id()).isNotNull();
        assertThat(receipt.documentId()).isEqualTo(documentId);
        assertThat(receipt.knowledgeBaseId()).isEqualTo(knowledgeBaseId);
        assertThat(receipt.merchantName()).isEqualTo("SHOP LTD");
        assertThat(receipt.purchaseDate()).isEqualTo(LocalDate.of(2026, 12, 17));
        assertThat(receipt.purchaseTime()).isEqualTo(LocalTime.of(10, 52));
        assertThat(receipt.currency()).isEqualTo(Currency.getInstance("EUR"));
        assertThat(receipt.lineItems()).containsExactly(milk);
        assertThat(receipt.adjustments()).extracting(ReceiptAdjustment::amount)
                .containsExactly(new BigDecimal("-0.50"));
        assertThat(receipt.taxes()).extracting(ReceiptTax::label).containsExactly("VAT A");
        assertThat(receipt.total()).isEqualTo(new BigDecimal("2.00"));
    }

    @Test
    void receiptWithOnlyATotalIsValid() {
        final Receipt receipt = receipt(List.of(), new BigDecimal("100.00"));

        assertThat(receipt.lineItems()).isEmpty();
        assertThat(receipt.total()).isEqualTo(new BigDecimal("100.00"));
    }

    @Test
    void receiptWithOnlyLineItemsIsValid() {
        final Receipt receipt = receipt(List.of(ReceiptLineItem.of("BREAD", null, null, null, null)), null);

        assertThat(receipt.total()).isNull();
    }

    @Test
    void receiptWithNeitherLineItemsNorATotalIsRejected() {
        assertThatThrownBy(() -> receipt(List.of(), null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Receipt has neither line items nor a total");
    }

    @Test
    void listsAreCopied() {
        final List<ReceiptLineItem> lineItems = new ArrayList<>(List.of(ReceiptLineItem.of("BREAD", null, null, null,
                null)));
        final Receipt receipt = receipt(lineItems, null);

        lineItems.clear();

        assertThat(receipt.lineItems()).hasSize(1);
    }

    @Test
    void lineItemNeedsADescription() {
        assertThatThrownBy(() -> ReceiptLineItem.of(" ", null, null, null, BigDecimal.ONE))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void adjustmentAndTaxNeedAnAmount() {
        assertThatThrownBy(() -> ReceiptAdjustment.of("COUPON", null)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> ReceiptTax.of("VAT", null, null)).isInstanceOf(NullPointerException.class);
    }

    private Receipt receipt(final List<ReceiptLineItem> lineItems, final BigDecimal total) {
        return Receipt.create(CreateReceipt.issue(documentId, knowledgeBaseId, null, null, null, null, lineItems,
                List.of(), List.of(), total));
    }
}
