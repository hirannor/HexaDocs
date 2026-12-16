package io.github.hirannor.hexadocs.adapter.persistence.jpa.ingestionjob;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface IngestionJobSpringDataJpaRepository extends Repository<IngestionJobEntity, Long> {
    IngestionJobEntity saveAndFlush(final IngestionJobEntity entity);

    Optional<IngestionJobEntity> findByIngestionJobId(final String ingestionJobId);

    /**
     * Loads a job with a row lock ({@code SELECT … FOR UPDATE}), waiting for a lock held by another transaction.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<IngestionJobEntity> findForUpdateByIngestionJobId(final String ingestionJobId);

    Optional<IngestionJobEntity> findByDocumentId(final String documentId);

    List<IngestionJobEntity> findByStatusIn(final List<JobStatusEntity> statuses);

    /**
     * Locks unfinished jobs without activity since the cutoff, least recently active first. Native SQL because of
     * PostgreSQL's {@code SKIP LOCKED}: jobs locked by the pipeline or another recovery run are skipped instead of
     * waited for. The returned entities are managed, and their locks are held until the surrounding transaction ends.
     */
    @Query(value = """
            SELECT * FROM HEX_INGESTION_JOBS
            WHERE STATUS IN ('PENDING', 'RUNNING')
              AND UPDATED_AT < :cutoff
            ORDER BY UPDATED_AT
            LIMIT :limit
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<IngestionJobEntity> findStalledForUpdate(@Param("cutoff") final Instant cutoff,
                                                  @Param("limit") final int limit);

    boolean existsByDocumentId(final String documentId);

    long countByKnowledgeBaseIdAndStatus(final String knowledgeBaseId, final JobStatusEntity status);
}
