package io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt;

import org.springframework.data.repository.Repository;

import java.util.Optional;

public interface ReceiptSpringDataJpaRepository extends Repository<ReceiptEntity, Long> {

    ReceiptEntity saveAndFlush(final ReceiptEntity entity);

    Optional<ReceiptEntity> findByDocumentId(final String documentId);
}
