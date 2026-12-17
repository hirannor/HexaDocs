package io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt;

import org.springframework.data.repository.Repository;

import java.util.List;

public interface ReceiptAdjustmentSpringDataJpaRepository extends Repository<ReceiptAdjustmentEntity, Long> {

    List<ReceiptAdjustmentEntity> saveAll(final Iterable<ReceiptAdjustmentEntity> entities);

    List<ReceiptAdjustmentEntity> findAllByReceiptIdOrderByLineNumberAsc(final String receiptId);
}
