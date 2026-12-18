package io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface ReceiptSpringDataJpaRepository extends Repository<ReceiptEntity, Long> {

    ReceiptEntity saveAndFlush(final ReceiptEntity entity);

    Optional<ReceiptEntity> findByDocumentId(final String documentId);

    List<ReceiptEntity> findAllByKnowledgeBaseIdAndContentFingerprintOrderByCreatedAtAscIdAsc(
            final String knowledgeBaseId, final String contentFingerprint);

    @Query("""
            select r from ReceiptEntity r
            where r.knowledgeBaseId = :knowledgeBaseId
              and (r.contentFingerprint = :contentFingerprint or r.purchaseDate = :purchaseDate)
            order by r.createdAt asc, r.id asc
            """)
    List<ReceiptEntity> findAllByKnowledgeBaseIdAndContentFingerprintOrPurchaseDate(
            @Param("knowledgeBaseId") final String knowledgeBaseId,
            @Param("contentFingerprint") final String contentFingerprint,
            @Param("purchaseDate") final LocalDate purchaseDate);
}
