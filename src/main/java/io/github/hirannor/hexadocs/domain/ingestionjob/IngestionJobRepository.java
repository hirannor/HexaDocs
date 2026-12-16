package io.github.hirannor.hexadocs.domain.ingestionjob;

import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface IngestionJobRepository {

    void save(final IngestionJob job);

    Optional<IngestionJob> findById(final IngestionJobId id);

    /**
     * Finds a job and locks it until the caller's transaction ends, waiting for a lock held by another transaction.
     * Use it to load a job for a state change, so the change is decided on the latest committed state and cannot
     * overwrite a concurrent one.
     *
     * @param id the job's identifier
     * @return the locked job, or empty if it does not exist
     */
    Optional<IngestionJob> findByIdForUpdate(final IngestionJobId id);

    Optional<IngestionJob> findByDocumentId(final DocumentId documentId);

    List<IngestionJob> findActiveJobs();

    /**
     * Locks and returns unfinished (PENDING or RUNNING) jobs whose last activity is before the cutoff, the least
     * recently active first. Jobs locked by another transaction are skipped instead of waited for. The locks are held
     * until the caller's transaction ends.
     *
     * @param cutoff the time before which a job's last activity must lie
     * @param limit  the maximum number of jobs to return
     * @return the locked stalled jobs
     */
    List<IngestionJob> findStalledForUpdate(final Instant cutoff, final int limit);

    boolean existsByDocumentId(final DocumentId documentId);

    /**
     * Counts the jobs of a knowledge base that are in the given status. A job belongs to exactly one document.
     *
     * @param knowledgeBaseId the knowledge base's identifier
     * @param status          the status to count
     * @return the number of matching jobs
     */
    long countByKnowledgeBaseIdAndStatus(final KnowledgeBaseId knowledgeBaseId, final JobStatus status);
}
