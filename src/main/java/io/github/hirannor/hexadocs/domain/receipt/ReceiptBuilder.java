package io.github.hirannor.hexadocs.domain.receipt;

import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Currency;
import java.util.List;

public class ReceiptBuilder {
    private ReceiptId id;
    private DocumentId documentId;
    private KnowledgeBaseId knowledgeBaseId;
    private ContentFingerprint contentFingerprint;
    private String merchantName;
    private LocalDate purchaseDate;
    private LocalTime purchaseTime;
    private Currency currency;
    private List<ReceiptLineItem> lineItems = List.of();
    private List<ReceiptAdjustment> adjustments = List.of();
    private List<ReceiptTax> taxes = List.of();
    private BigDecimal total;
    private ReceiptValidationStatus validationStatus = ReceiptValidationStatus.PENDING;
    private List<ReceiptValidationFinding> validationFindings = List.of();
    private ReceiptDuplicateStatus duplicateStatus = ReceiptDuplicateStatus.PENDING;
    private ReceiptId duplicateOf;
    private Instant reviewedAt;

    public ReceiptBuilder id(final ReceiptId id) {
        this.id = id;
        return this;
    }

    public ReceiptBuilder documentId(final DocumentId documentId) {
        this.documentId = documentId;
        return this;
    }

    public ReceiptBuilder knowledgeBaseId(final KnowledgeBaseId knowledgeBaseId) {
        this.knowledgeBaseId = knowledgeBaseId;
        return this;
    }

    public ReceiptBuilder contentFingerprint(final ContentFingerprint contentFingerprint) {
        this.contentFingerprint = contentFingerprint;
        return this;
    }

    public ReceiptBuilder merchantName(final String merchantName) {
        this.merchantName = merchantName;
        return this;
    }

    public ReceiptBuilder purchaseDate(final LocalDate purchaseDate) {
        this.purchaseDate = purchaseDate;
        return this;
    }

    public ReceiptBuilder purchaseTime(final LocalTime purchaseTime) {
        this.purchaseTime = purchaseTime;
        return this;
    }

    public ReceiptBuilder currency(final Currency currency) {
        this.currency = currency;
        return this;
    }

    public ReceiptBuilder lineItems(final List<ReceiptLineItem> lineItems) {
        this.lineItems = lineItems;
        return this;
    }

    public ReceiptBuilder adjustments(final List<ReceiptAdjustment> adjustments) {
        this.adjustments = adjustments;
        return this;
    }

    public ReceiptBuilder taxes(final List<ReceiptTax> taxes) {
        this.taxes = taxes;
        return this;
    }

    public ReceiptBuilder total(final BigDecimal total) {
        this.total = total;
        return this;
    }

    public ReceiptBuilder validationStatus(final ReceiptValidationStatus validationStatus) {
        this.validationStatus = validationStatus;
        return this;
    }

    public ReceiptBuilder validationFindings(final List<ReceiptValidationFinding> validationFindings) {
        this.validationFindings = validationFindings;
        return this;
    }

    public ReceiptBuilder duplicateStatus(final ReceiptDuplicateStatus duplicateStatus) {
        this.duplicateStatus = duplicateStatus;
        return this;
    }

    public ReceiptBuilder duplicateOf(final ReceiptId duplicateOf) {
        this.duplicateOf = duplicateOf;
        return this;
    }

    public ReceiptBuilder reviewedAt(final Instant reviewedAt) {
        this.reviewedAt = reviewedAt;
        return this;
    }

    public Receipt create() {
        return new Receipt(id, documentId, knowledgeBaseId, contentFingerprint, merchantName, purchaseDate,
                purchaseTime, currency, lineItems, adjustments, taxes, total, validationStatus, validationFindings,
                duplicateStatus, duplicateOf, reviewedAt);
    }
}
