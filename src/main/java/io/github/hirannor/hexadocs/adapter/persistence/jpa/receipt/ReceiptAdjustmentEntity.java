package io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;

@Entity
@Table(name = "HEX_RECEIPT_ADJUSTMENTS",
        uniqueConstraints = @UniqueConstraint(name = "UK_RECEIPT_ADJUSTMENT_LINE",
                columnNames = {"RECEIPT_ID", "LINE_NUMBER"}))
public class ReceiptAdjustmentEntity {

    private static final int ALLOCATION_SIZE = 5;

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE,
            generator = "receipt_adjustment_seq")
    @SequenceGenerator(name = "receipt_adjustment_seq",
            sequenceName = "receipt_adjustment_seq",
            allocationSize = ALLOCATION_SIZE)
    private Long id;

    @Column(name = "RECEIPT_ID",
            nullable = false)
    private String receiptId;

    @Column(name = "LINE_NUMBER",
            nullable = false)
    private int lineNumber;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "DESCRIPTION", columnDefinition = "TEXT")
    private String description;

    @Column(name = "AMOUNT", precision = 19, scale = 4,
            nullable = false)
    private BigDecimal amount;

    public ReceiptAdjustmentEntity() {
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

    public int getLineNumber() {
        return lineNumber;
    }

    public void setLineNumber(final int lineNumber) {
        this.lineNumber = lineNumber;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(final String description) {
        this.description = description;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public void setAmount(final BigDecimal amount) {
        this.amount = amount;
    }
}
