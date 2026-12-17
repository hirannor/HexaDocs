package io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt;

import org.springframework.data.repository.Repository;

import java.util.List;

public interface ReceiptLineItemSpringDataJpaRepository extends Repository<ReceiptLineItemEntity, Long> {

    List<ReceiptLineItemEntity> saveAll(final Iterable<ReceiptLineItemEntity> entities);

    List<ReceiptLineItemEntity> findAllByReceiptIdOrderByLineNumberAsc(final String receiptId);
}
