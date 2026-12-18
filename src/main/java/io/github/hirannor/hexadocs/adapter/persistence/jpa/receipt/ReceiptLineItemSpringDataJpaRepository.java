package io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt;

import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ReceiptLineItemSpringDataJpaRepository extends Repository<ReceiptLineItemEntity, Long> {

    List<ReceiptLineItemEntity> saveAll(final Iterable<ReceiptLineItemEntity> entities);

    List<ReceiptLineItemEntity> findAllByReceiptIdOrderByLineNumberAsc(final String receiptId);

    /**
     * Deletes the receipt's line items at once, so rows with the same line numbers can be inserted right after. Pending
     * changes are flushed first.
     */
    @Modifying(flushAutomatically = true)
    @Query("delete from ReceiptLineItemEntity i where i.receiptId = :receiptId")
    void deleteAllByReceiptId(@Param("receiptId") final String receiptId);
}
