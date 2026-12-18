package io.github.hirannor.hexadocs.adapter.persistence.jpa.receipt;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ReceiptSpringDataJpaRepository extends Repository<ReceiptEntity, Long> {

    ReceiptEntity saveAndFlush(final ReceiptEntity entity);

    Optional<ReceiptEntity> findByDocumentId(final String documentId);

    Optional<ReceiptEntity> findByReceiptId(final String receiptId);

    /**
     * Loads a receipt with a row lock ({@code SELECT … FOR UPDATE}), waiting for a lock held by another transaction.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<ReceiptEntity> findForUpdateByReceiptId(final String receiptId);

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

    /**
     * The receipts with one of the given statuses, latest stored first. A criterion that doesn't apply is passed as
     * every value of its enum, so no {@code NULL} parameter reaches the query.
     */
    @Query("""
            select r from ReceiptEntity r
            where r.validationStatus in :validationStatuses
              and r.duplicateStatus in :duplicateStatuses
            order by r.createdAt desc, r.id desc
            """)
    List<ReceiptEntity> findAllByStatuses(
            @Param("validationStatuses") final Collection<ReceiptValidationStatusEntity> validationStatuses,
            @Param("duplicateStatuses") final Collection<ReceiptDuplicateStatusEntity> duplicateStatuses);

    /**
     * Like {@link #findAllByStatuses(Collection, Collection)}, within one knowledge base.
     */
    @Query("""
            select r from ReceiptEntity r
            where r.knowledgeBaseId = :knowledgeBaseId
              and r.validationStatus in :validationStatuses
              and r.duplicateStatus in :duplicateStatuses
            order by r.createdAt desc, r.id desc
            """)
    List<ReceiptEntity> findAllByKnowledgeBaseIdAndStatuses(
            @Param("knowledgeBaseId") final String knowledgeBaseId,
            @Param("validationStatuses") final Collection<ReceiptValidationStatusEntity> validationStatuses,
            @Param("duplicateStatuses") final Collection<ReceiptDuplicateStatusEntity> duplicateStatuses);
}
