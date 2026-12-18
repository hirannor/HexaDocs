package io.github.hirannor.hexadocs.adapter.persistence.jpa.product;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

/**
 * A row of {@code HEX_PRODUCT_MAPPINGS}.
 *
 * <p>The id has no {@code @GeneratedValue} on purpose: rows are only inserted by the native
 * {@code INSERT … ON CONFLICT DO NOTHING} in {@link ProductMappingSpringDataJpaRepository}, which takes the id from
 * {@code nextval('product_mapping_seq')}. Hibernate never inserts this entity, so native and Hibernate-generated ids
 * are never mixed.</p>
 */
@Entity
@Table(name = "HEX_PRODUCT_MAPPINGS")
public class ProductMappingEntity {

    @Id
    private Long id;

    @Column(name = "MAPPING_ID",
            nullable = false,
            unique = true)
    private String mappingId;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "PRINTED_NAME_KEY", columnDefinition = "TEXT",
            nullable = false)
    private String printedNameKey;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "MERCHANT_KEY", columnDefinition = "TEXT")
    private String merchantKey;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "PRODUCT_NAME", columnDefinition = "TEXT",
            nullable = false)
    private String productName;

    @Column(name = "CATEGORY_CODE", length = 32,
            nullable = false)
    private String categoryCode;

    @Column(name = "CREATED_AT",
            nullable = false)
    private Instant createdAt;

    public ProductMappingEntity() {
    }

    public Long getId() {
        return id;
    }

    public void setId(final Long id) {
        this.id = id;
    }

    public String getMappingId() {
        return mappingId;
    }

    public void setMappingId(final String mappingId) {
        this.mappingId = mappingId;
    }

    public String getPrintedNameKey() {
        return printedNameKey;
    }

    public void setPrintedNameKey(final String printedNameKey) {
        this.printedNameKey = printedNameKey;
    }

    public String getMerchantKey() {
        return merchantKey;
    }

    public void setMerchantKey(final String merchantKey) {
        this.merchantKey = merchantKey;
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

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(final Instant createdAt) {
        this.createdAt = createdAt;
    }
}
