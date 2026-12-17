package io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt;

import org.springframework.data.repository.Repository;

import java.util.List;

public interface ReceiptTaxSpringDataJpaRepository extends Repository<ReceiptTaxEntity, Long> {

    List<ReceiptTaxEntity> saveAll(final Iterable<ReceiptTaxEntity> entities);

    List<ReceiptTaxEntity> findAllByReceiptIdOrderByLineNumberAsc(final String receiptId);
}
