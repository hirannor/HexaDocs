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
@Table(name = "HEX_RECEIPT_TAXES",
        uniqueConstraints = @UniqueConstraint(name = "UK_RECEIPT_TAX_LINE",
                columnNames = {"RECEIPT_ID", "LINE_NUMBER"}))
public class ReceiptTaxEntity {

    private static final int ALLOCATION_SIZE = 5;

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE,
            generator = "receipt_tax_seq")
    @SequenceGenerator(name = "receipt_tax_seq",
            sequenceName = "receipt_tax_seq",
            allocationSize = ALLOCATION_SIZE)
    private Long id;

    @Column(name = "RECEIPT_ID",
            nullable = false)
    private String receiptId;

    @Column(name = "LINE_NUMBER",
            nullable = false)
    private int lineNumber;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "LABEL", columnDefinition = "TEXT")
    private String label;

    @Column(name = "RATE", precision = 7, scale = 4)
    private BigDecimal rate;

    @Column(name = "AMOUNT", precision = 19, scale = 4,
            nullable = false)
    private BigDecimal amount;

    public ReceiptTaxEntity() {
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

    public String getLabel() {
        return label;
    }

    public void setLabel(final String label) {
        this.label = label;
    }

    public BigDecimal getRate() {
        return rate;
    }

    public void setRate(final BigDecimal rate) {
        this.rate = rate;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public void setAmount(final BigDecimal amount) {
        this.amount = amount;
    }
}
