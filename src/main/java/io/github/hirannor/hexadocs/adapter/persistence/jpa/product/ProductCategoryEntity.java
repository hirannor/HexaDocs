package io.github.hirannor.hexadocs.adapter.persistence.jpa.product;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * A row of the {@code HEX_PRODUCT_CATEGORIES} reference data. The natural key {@code CODE} is the id: the rows are
 * written by Liquibase only and never inserted by Hibernate.
 */
@Entity
@Table(name = "HEX_PRODUCT_CATEGORIES")
public class ProductCategoryEntity {

    @Id
    @Column(name = "CODE", length = 32)
    private String code;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "NAME", columnDefinition = "TEXT",
            nullable = false)
    private String name;

    public ProductCategoryEntity() {
    }

    public String getCode() {
        return code;
    }

    public void setCode(final String code) {
        this.code = code;
    }

    public String getName() {
        return name;
    }

    public void setName(final String name) {
        this.name = name;
    }
}
