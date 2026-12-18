package io.github.hirannor.hexadocs.adapter.persistence.jpa.product;

import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ProductMappingSpringDataJpaRepository extends Repository<ProductMappingEntity, Long> {

    /**
     * Inserts a mapping with an id from {@code product_mapping_seq}. Native SQL because of PostgreSQL's
     * {@code ON CONFLICT}: when a mapping with the same printed name and merchant exists, also for any merchant
     * ({@code NULLS NOT DISTINCT}), nothing is inserted instead of failing the caller's transaction. A conflicting row
     * of a concurrent transaction is waited for. The merchant is cast so that a {@code NULL} has a type.
     *
     * @return 1 if the row was inserted, 0 if a mapping with the key already exists
     */
    @Modifying
    @Query(value = """
            INSERT INTO HEX_PRODUCT_MAPPINGS
                (ID, MAPPING_ID, PRINTED_NAME_KEY, MERCHANT_KEY, PRODUCT_NAME, CATEGORY_CODE, CREATED_AT)
            VALUES (nextval('product_mapping_seq'), :mappingId, :printedNameKey, CAST(:merchantKey AS TEXT),
                    :productName, :categoryCode, :createdAt)
            ON CONFLICT ON CONSTRAINT UK_PRODUCT_MAPPING_KEY DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(@Param("mappingId") String mappingId, @Param("printedNameKey") String printedNameKey,
                       @Param("merchantKey") String merchantKey, @Param("productName") String productName,
                       @Param("categoryCode") String categoryCode, @Param("createdAt") Instant createdAt);

    /**
     * Inserts a mapping like {@link #insertIfAbsent}, but when one with the same key exists, replaces that row's
     * product name and category instead (its id and creation time stay). Native SQL because of PostgreSQL's
     * {@code ON CONFLICT … DO UPDATE}, which also settles two concurrent writers of the same key without an error.
     */
    @Modifying
    @Query(value = """
            INSERT INTO HEX_PRODUCT_MAPPINGS
                (ID, MAPPING_ID, PRINTED_NAME_KEY, MERCHANT_KEY, PRODUCT_NAME, CATEGORY_CODE, CREATED_AT)
            VALUES (nextval('product_mapping_seq'), :mappingId, :printedNameKey, CAST(:merchantKey AS TEXT),
                    :productName, :categoryCode, :createdAt)
            ON CONFLICT ON CONSTRAINT UK_PRODUCT_MAPPING_KEY
            DO UPDATE SET PRODUCT_NAME = EXCLUDED.PRODUCT_NAME, CATEGORY_CODE = EXCLUDED.CATEGORY_CODE
            """, nativeQuery = true)
    int upsert(@Param("mappingId") String mappingId, @Param("printedNameKey") String printedNameKey,
               @Param("merchantKey") String merchantKey, @Param("productName") String productName,
               @Param("categoryCode") String categoryCode, @Param("createdAt") Instant createdAt);

    Optional<ProductMappingEntity> findByPrintedNameKeyAndMerchantKey(String printedNameKey, String merchantKey);

    Optional<ProductMappingEntity> findByPrintedNameKeyAndMerchantKeyIsNull(String printedNameKey);

    List<ProductMappingEntity> findAllByMerchantKeyAndPrintedNameKeyIn(String merchantKey,
                                                                      Collection<String> printedNameKeys);

    List<ProductMappingEntity> findAllByMerchantKeyIsNullAndPrintedNameKeyIn(Collection<String> printedNameKeys);
}
