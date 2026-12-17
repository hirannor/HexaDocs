package io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt;

import org.springframework.data.repository.Repository;

import java.util.List;

public interface ReceiptValidationFindingSpringDataJpaRepository
        extends Repository<ReceiptValidationFindingEntity, Long> {

    List<ReceiptValidationFindingEntity> saveAll(final Iterable<ReceiptValidationFindingEntity> entities);

    List<ReceiptValidationFindingEntity> findAllByReceiptIdOrderByFindingNumberAsc(final String receiptId);
}
