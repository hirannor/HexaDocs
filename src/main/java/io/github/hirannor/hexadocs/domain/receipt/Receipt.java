package io.github.hirannor.hexadocs.domain.receipt;

import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;
import io.github.hirannor.hexadocs.infrastructure.aggregate.AggregateRoot;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Currency;
import java.util.List;
import java.util.Objects;

/**
 * The structured data of a receipt, extracted from one uploaded {@code Document}. Every value is copied from the
 * printed receipt and is {@code null} (or an empty list) when it is not printed. No amount is calculated from the
 * others: totals and sums are SQL's job, and checking them is validation's.
 * <p>
 * A receipt has at least one line item or a printed total; anything less is not a usable receipt.
 */
public class Receipt extends AggregateRoot {

    private final ReceiptId id;
    private final DocumentId documentId;
    private final KnowledgeBaseId knowledgeBaseId;
    private final String merchantName;
    private final LocalDate purchaseDate;
    private final LocalTime purchaseTime;
    private final Currency currency;
    private final List<ReceiptLineItem> lineItems;
    private final List<ReceiptAdjustment> adjustments;
    private final List<ReceiptTax> taxes;
    private final BigDecimal total;

    Receipt(final ReceiptId id, final DocumentId documentId, final KnowledgeBaseId knowledgeBaseId,
            final String merchantName, final LocalDate purchaseDate, final LocalTime purchaseTime,
            final Currency currency, final List<ReceiptLineItem> lineItems,
            final List<ReceiptAdjustment> adjustments, final List<ReceiptTax> taxes, final BigDecimal total) {
        this.id = Objects.requireNonNull(id);
        this.documentId = Objects.requireNonNull(documentId);
        this.knowledgeBaseId = Objects.requireNonNull(knowledgeBaseId);
        this.merchantName = merchantName;
        this.purchaseDate = purchaseDate;
        this.purchaseTime = purchaseTime;
        this.currency = currency;
        this.lineItems = List.copyOf(Objects.requireNonNull(lineItems));
        this.adjustments = List.copyOf(Objects.requireNonNull(adjustments));
        this.taxes = List.copyOf(Objects.requireNonNull(taxes));
        this.total = total;

        if (this.lineItems.isEmpty() && total == null) {
            throw new IllegalArgumentException("Receipt has neither line items nor a total");
        }
    }

    public static ReceiptBuilder empty() {
        return new ReceiptBuilder();
    }

    /**
     * Creates the receipt of a document from its extracted values.
     *
     * @throws IllegalArgumentException if the receipt has neither line items nor a total
     */
    public static Receipt create(final CreateReceipt command) {
        return new ReceiptBuilder().id(ReceiptId.generate()).documentId(command.documentId())
                .knowledgeBaseId(command.knowledgeBaseId()).merchantName(command.merchantName())
                .purchaseDate(command.purchaseDate()).purchaseTime(command.purchaseTime())
                .currency(command.currency()).lineItems(command.lineItems()).adjustments(command.adjustments())
                .taxes(command.taxes()).total(command.total()).create();
    }

    public ReceiptId id() {
        return id;
    }

    public DocumentId documentId() {
        return documentId;
    }

    public KnowledgeBaseId knowledgeBaseId() {
        return knowledgeBaseId;
    }

    public String merchantName() {
        return merchantName;
    }

    public LocalDate purchaseDate() {
        return purchaseDate;
    }

    public LocalTime purchaseTime() {
        return purchaseTime;
    }

    public Currency currency() {
        return currency;
    }

    public List<ReceiptLineItem> lineItems() {
        return lineItems;
    }

    public List<ReceiptAdjustment> adjustments() {
        return adjustments;
    }

    public List<ReceiptTax> taxes() {
        return taxes;
    }

    public BigDecimal total() {
        return total;
    }
}
