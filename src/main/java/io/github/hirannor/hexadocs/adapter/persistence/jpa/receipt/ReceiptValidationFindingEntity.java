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
import jakarta.persistence.UniqueConstraint;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "HEX_RECEIPT_VALIDATION_FINDINGS",
        uniqueConstraints = @UniqueConstraint(name = "UK_RECEIPT_VALIDATION_FINDING_NUMBER",
                columnNames = {"RECEIPT_ID", "FINDING_NUMBER"}))
public class ReceiptValidationFindingEntity {

    private static final int ALLOCATION_SIZE = 5;

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE,
            generator = "receipt_validation_finding_seq")
    @SequenceGenerator(name = "receipt_validation_finding_seq",
            sequenceName = "receipt_validation_finding_seq",
            allocationSize = ALLOCATION_SIZE)
    private Long id;

    @Column(name = "RECEIPT_ID",
            nullable = false)
    private String receiptId;

    @Column(name = "FINDING_NUMBER",
            nullable = false)
    private int findingNumber;

    @Enumerated(EnumType.STRING)
    @Column(name = "CODE",
            nullable = false,
            length = 32)
    private ReceiptValidationCodeEntity code;

    @Column(name = "LINE_NUMBER")
    private Integer lineNumber;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "MESSAGE", columnDefinition = "TEXT",
            nullable = false)
    private String message;

    public ReceiptValidationFindingEntity() {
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

    public int getFindingNumber() {
        return findingNumber;
    }

    public void setFindingNumber(final int findingNumber) {
        this.findingNumber = findingNumber;
    }

    public ReceiptValidationCodeEntity getCode() {
        return code;
    }

    public void setCode(final ReceiptValidationCodeEntity code) {
        this.code = code;
    }

    public Integer getLineNumber() {
        return lineNumber;
    }

    public void setLineNumber(final Integer lineNumber) {
        this.lineNumber = lineNumber;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(final String message) {
        this.message = message;
    }
}
