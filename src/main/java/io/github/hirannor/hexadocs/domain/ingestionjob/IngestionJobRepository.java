package io.github.hirannor.hexadocs.domain.ingestionjob;

import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Stores and loads {@link IngestionJob} aggregates, which track a document through the ingestion pipeline. A document
 * has at most one job. A state change loads the job with {@link #findByIdForUpdate}, applies the job's own transition
 * and saves it in the same transaction.
 */
public interface IngestionJobRepository {

    /**
     * Stores a job, creating or updating it. The change is flushed at once, so a constraint violation surfaces here.
     *
     * @param job the job to store
     */
    void save(final IngestionJob job);

    /**
     * Finds a job by its identifier without locking it. Use it for reads and checks only; a state change loads the
     * job with {@link #findByIdForUpdate}.
     *
     * @param id the job's identifier
     * @return the job, or empty if it does not exist
     */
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

    /**
     * Finds the job of a document without locking it.
     *
     * @param documentId the document's identifier
     * @return the document's job, or empty if it has none
     */
    Optional<IngestionJob> findByDocumentId(final DocumentId documentId);

    /**
     * Finds all unfinished (PENDING or RUNNING) jobs without locking them.
     *
     * @return the unfinished jobs, empty if there are none
     */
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

    /**
     * Checks whether a document already has a job.
     *
     * @param documentId the document's identifier
     * @return {@code true} if the document has a job
     */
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
