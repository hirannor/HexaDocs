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
 * <p>
 * A new receipt is {@link ReceiptValidationStatus#PENDING} until {@link #validate(ReceiptValidator)} records the
 * outcome of the deterministic checks. Validating never changes a printed value, and findings never reject the
 * receipt: they mark it {@link ReceiptValidationStatus#NEEDS_REVIEW}.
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
    private ReceiptValidationStatus validationStatus;
    private List<ReceiptValidationFinding> validationFindings;

    Receipt(final ReceiptId id, final DocumentId documentId, final KnowledgeBaseId knowledgeBaseId,
            final String merchantName, final LocalDate purchaseDate, final LocalTime purchaseTime,
            final Currency currency, final List<ReceiptLineItem> lineItems,
            final List<ReceiptAdjustment> adjustments, final List<ReceiptTax> taxes, final BigDecimal total,
            final ReceiptValidationStatus validationStatus,
            final List<ReceiptValidationFinding> validationFindings) {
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
        this.validationStatus = Objects.requireNonNull(validationStatus);
        this.validationFindings = List.copyOf(Objects.requireNonNull(validationFindings));

        if (this.lineItems.isEmpty() && total == null) {
            throw new IllegalArgumentException("Receipt has neither line items nor a total");
        }

        if ((validationStatus == ReceiptValidationStatus.NEEDS_REVIEW) == this.validationFindings.isEmpty()) {
            throw new IllegalArgumentException(
                    "A receipt has validation findings exactly when it needs review: " + validationStatus);
        }
    }

    public static ReceiptBuilder empty() {
        return new ReceiptBuilder();
    }

    /**
     * Creates the receipt of a document from its extracted values. It is {@link ReceiptValidationStatus#PENDING}
     * until {@link #validate(ReceiptValidator)} is called.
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

    /**
     * Checks the printed values with the validator and records its status and findings, replacing any earlier
     * outcome, so it can be called again whenever the values may have changed. No printed value is changed.
     *
     * @param validator the rules and tolerance to check with
     */
    public void validate(final ReceiptValidator validator) {
        final ReceiptValidation outcome = Objects.requireNonNull(validator).validate(this);

        this.validationStatus = outcome.status();
        this.validationFindings = outcome.findings();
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

    public ReceiptValidationStatus validationStatus() {
        return validationStatus;
    }

    /**
     * What validation found, in the order of the checks. Empty unless the receipt needs review.
     */
    public List<ReceiptValidationFinding> validationFindings() {
        return validationFindings;
    }
}
