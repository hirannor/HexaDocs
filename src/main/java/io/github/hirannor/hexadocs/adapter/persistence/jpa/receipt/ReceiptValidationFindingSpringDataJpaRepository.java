package io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt;

import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ReceiptValidationFindingSpringDataJpaRepository
        extends Repository<ReceiptValidationFindingEntity, Long> {

    List<ReceiptValidationFindingEntity> saveAll(final Iterable<ReceiptValidationFindingEntity> entities);

    List<ReceiptValidationFindingEntity> findAllByReceiptIdOrderByFindingNumberAsc(final String receiptId);

    /**
     * Deletes the receipt's findings at once, so rows with the same finding numbers can be inserted right after.
     * Pending changes are flushed first.
     */
    @Modifying(flushAutomatically = true)
    @Query("delete from ReceiptValidationFindingEntity f where f.receiptId = :receiptId")
    void deleteAllByReceiptId(@Param("receiptId") final String receiptId);
}
