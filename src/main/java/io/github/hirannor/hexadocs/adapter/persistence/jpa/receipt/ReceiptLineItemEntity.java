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
@Table(name = "HEX_RECEIPT_LINE_ITEMS",
        uniqueConstraints = @UniqueConstraint(name = "UK_RECEIPT_LINE_ITEM_LINE",
                columnNames = {"RECEIPT_ID", "LINE_NUMBER"}))
public class ReceiptLineItemEntity {

    private static final int ALLOCATION_SIZE = 5;

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE,
            generator = "receipt_line_item_seq")
    @SequenceGenerator(name = "receipt_line_item_seq",
            sequenceName = "receipt_line_item_seq",
            allocationSize = ALLOCATION_SIZE)
    private Long id;

    @Column(name = "RECEIPT_ID",
            nullable = false)
    private String receiptId;

    @Column(name = "LINE_NUMBER",
            nullable = false)
    private int lineNumber;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "DESCRIPTION", columnDefinition = "TEXT",
            nullable = false)
    private String description;

    @Column(name = "QUANTITY", precision = 19, scale = 4)
    private BigDecimal quantity;

    @Column(name = "UNIT_PRICE", precision = 19, scale = 4)
    private BigDecimal unitPrice;

    @Column(name = "DISCOUNT_AMOUNT", precision = 19, scale = 4)
    private BigDecimal discountAmount;

    @Column(name = "LINE_TOTAL", precision = 19, scale = 4)
    private BigDecimal lineTotal;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "PRODUCT_NAME", columnDefinition = "TEXT")
    private String productName;

    @Column(name = "CATEGORY_CODE", length = 32)
    private String categoryCode;

    public ReceiptLineItemEntity() {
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

    public BigDecimal getQuantity() {
        return quantity;
    }

    public void setQuantity(final BigDecimal quantity) {
        this.quantity = quantity;
    }

    public BigDecimal getUnitPrice() {
        return unitPrice;
    }

    public void setUnitPrice(final BigDecimal unitPrice) {
        this.unitPrice = unitPrice;
    }

    public BigDecimal getDiscountAmount() {
        return discountAmount;
    }

    public void setDiscountAmount(final BigDecimal discountAmount) {
        this.discountAmount = discountAmount;
    }

    public BigDecimal getLineTotal() {
        return lineTotal;
    }

    public void setLineTotal(final BigDecimal lineTotal) {
        this.lineTotal = lineTotal;
    }

    public String getProductName() {
        return productName;
    }

    public void setProductName(final String productName) {
        this.productName = productName;
    }

    public String getCategoryCode() {
        return categoryCode;
    }

    public void setCategoryCode(final String categoryCode) {
        this.categoryCode = categoryCode;
    }
}
