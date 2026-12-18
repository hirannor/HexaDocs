package io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;

@Entity
@Table(name = "HEX_RECEIPTS")
public class ReceiptEntity {

    private static final int ALLOCATION_SIZE = 5;

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE,
            generator = "receipt_seq")
    @SequenceGenerator(name = "receipt_seq",
            sequenceName = "receipt_seq",
            allocationSize = ALLOCATION_SIZE)
    private Long id;

    @Column(name = "RECEIPT_ID",
            nullable = false,
            unique = true)
    private String receiptId;

    @Column(name = "DOCUMENT_ID",
            nullable = false,
            unique = true)
    private String documentId;

    @Column(name = "KNOWLEDGE_BASE_ID",
            nullable = false)
    private String knowledgeBaseId;

    @Column(name = "CONTENT_FINGERPRINT",
            nullable = false,
            length = 64)
    private String contentFingerprint;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "MERCHANT_NAME", columnDefinition = "TEXT")
    private String merchantName;

    @Column(name = "PURCHASE_DATE")
    private LocalDate purchaseDate;

    @Column(name = "PURCHASE_TIME")
    private LocalTime purchaseTime;

    @Column(name = "CURRENCY_CODE", length = 3)
    private String currencyCode;

    @Column(name = "TOTAL_AMOUNT", precision = 19, scale = 4)
    private BigDecimal totalAmount;

    @Enumerated(EnumType.STRING)
    @Column(name = "VALIDATION_STATUS",
            nullable = false,
            length = 16)
    private ReceiptValidationStatusEntity validationStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "DUPLICATE_STATUS",
            nullable = false,
            length = 16)
    private ReceiptDuplicateStatusEntity duplicateStatus;

    @Column(name = "DUPLICATE_OF_RECEIPT_ID", length = 64)
    private String duplicateOfReceiptId;

    @Column(name = "REVIEWED_AT")
    private Instant reviewedAt;

    @Column(name = "CREATED_AT",
            nullable = false)
    private Instant createdAt;

    public ReceiptEntity() {
    }

    public Long getId() {
        return id;
    }

    public void setId(final Long id) {
        this.id = id;
    }

    public String getReceiptId() {
        return receiptId;
    }

    public void setReceiptId(final String receiptId) {
        this.receiptId = receiptId;
    }

    public String getDocumentId() {
        return documentId;
    }

    public void setDocumentId(final String documentId) {
        this.documentId = documentId;
    }

    public String getKnowledgeBaseId() {
        return knowledgeBaseId;
    }

    public void setKnowledgeBaseId(final String knowledgeBaseId) {
        this.knowledgeBaseId = knowledgeBaseId;
    }

    public String getContentFingerprint() {
        return contentFingerprint;
    }

    public void setContentFingerprint(final String contentFingerprint) {
        this.contentFingerprint = contentFingerprint;
    }

    public String getMerchantName() {
        return merchantName;
    }

    public void setMerchantName(final String merchantName) {
        this.merchantName = merchantName;
    }

    public LocalDate getPurchaseDate() {
        return purchaseDate;
    }

    public void setPurchaseDate(final LocalDate purchaseDate) {
        this.purchaseDate = purchaseDate;
    }

    public LocalTime getPurchaseTime() {
        return purchaseTime;
    }

    public void setPurchaseTime(final LocalTime purchaseTime) {
        this.purchaseTime = purchaseTime;
    }

    public String getCurrencyCode() {
        return currencyCode;
    }

    public void setCurrencyCode(final String currencyCode) {
        this.currencyCode = currencyCode;
    }

    public BigDecimal getTotalAmount() {
        return totalAmount;
    }

    public void setTotalAmount(final BigDecimal totalAmount) {
        this.totalAmount = totalAmount;
    }

    public ReceiptValidationStatusEntity getValidationStatus() {
        return validationStatus;
    }

    public void setValidationStatus(final ReceiptValidationStatusEntity validationStatus) {
        this.validationStatus = validationStatus;
    }

    public ReceiptDuplicateStatusEntity getDuplicateStatus() {
        return duplicateStatus;
    }

    public void setDuplicateStatus(final ReceiptDuplicateStatusEntity duplicateStatus) {
        this.duplicateStatus = duplicateStatus;
    }

    public String getDuplicateOfReceiptId() {
        return duplicateOfReceiptId;
    }

    public void setDuplicateOfReceiptId(final String duplicateOfReceiptId) {
        this.duplicateOfReceiptId = duplicateOfReceiptId;
    }

    public Instant getReviewedAt() {
        return reviewedAt;
    }

    public void setReviewedAt(final Instant reviewedAt) {
        this.reviewedAt = reviewedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(final Instant createdAt) {
        this.createdAt = createdAt;
    }
}
