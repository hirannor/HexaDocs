package io.github.hirannor.hexadocs.domain.ingestionjob;

import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;
import io.github.hirannor.hexadocs.infrastructure.aggregate.AggregateRoot;

import java.time.Instant;
import java.util.Objects;

public class IngestionJob extends AggregateRoot {

    private final IngestionJobId id;
    private final DocumentId documentId;
    private final KnowledgeBaseId knowledgeBaseId;

    private String error;
    private JobStatus status;
    private boolean textExtracted;
    private boolean documentClassified;
    private Instant updatedAt;
    private int recoveryAttempts;

    IngestionJob(final IngestionJobId id, final DocumentId documentId, final KnowledgeBaseId knowledgeBaseId,
                 final JobStatus status, final String error, final boolean textExtracted,
                 final boolean documentClassified, final Instant updatedAt, final int recoveryAttempts) {
        this.id = Objects.requireNonNull(id);
        this.documentId = Objects.requireNonNull(documentId);
        this.knowledgeBaseId = Objects.requireNonNull(knowledgeBaseId);
        this.status = Objects.requireNonNull(status);
        this.error = error;
        this.textExtracted = textExtracted;
        this.documentClassified = documentClassified;
        this.updatedAt = Objects.requireNonNull(updatedAt);

        if (recoveryAttempts < 0) {
            throw new IllegalArgumentException("Recovery attempts can't be negative: " + recoveryAttempts);
        }

        this.recoveryAttempts = recoveryAttempts;
    }

    public static IngestionJobBuilder empty() {
        return new IngestionJobBuilder();
    }

    public static IngestionJob create(StartIngestionJob command) {
        return new IngestionJobBuilder().id(IngestionJobId.generate()).documentId(command.documentId())
                .kbId(command.knowledgeBaseId()).status(JobStatus.PENDING).textExtracted(false)
                .documentClassified(false).updatedAt(Instant.now()).recoveryAttempts(0).create();
    }

    public void start() {
        if (status != JobStatus.PENDING) {
            throw new IllegalStateException("Job already started or finished: " + id);
        }

        status = JobStatus.RUNNING;
        touch();

        addEvent(IngestionJobStarted.record(id, documentId, knowledgeBaseId));
    }

    /**
     * Records that text extraction succeeded, so a duplicate extraction run or its failure is ignored afterwards.
     * Idempotent, and a no-op for a finished job.
     */
    public void markTextExtracted() {
        if (isFinished()) {
            return;
        }

        requireStarted();

        if (textExtracted) {
            return;
        }

        textExtracted = true;
        touch();
    }

    /**
     * Records that document classification succeeded, so a duplicate classification run or its failure is ignored
     * afterwards. Idempotent, and a no-op for a finished job.
     *
     * @throws IllegalStateException if the job has not started or its text has not been extracted
     */
    public void markDocumentClassified() {
        if (isFinished()) {
            return;
        }

        requireStarted();

        if (!textExtracted) {
            throw new IllegalStateException("Job text not extracted: " + id);
        }

        if (documentClassified) {
            return;
        }

        documentClassified = true;
        touch();
    }

    /**
     * Completes the job. A no-op for a finished job: COMPLETED and FAILED are terminal, so a duplicate event never
     * changes them.
     */
    public void complete() {
        if (isFinished()) {
            return;
        }

        requireStarted();

        status = JobStatus.COMPLETED;
        touch();
    }

    /**
     * Fails the job. A no-op for a finished job, so a duplicate failure never overrides a completed job or the
     * original error of a failed one.
     */
    public void fail(final String error) {
        if (isFinished()) {
            return;
        }

        requireStarted();

        this.status = JobStatus.FAILED;
        this.error = error;
        touch();
    }

    /**
     * Records an attempt to recover the stalled job. The attempt counts as activity, so the job is considered
     * stalled again only after another full stall threshold. Re-driving the job's current stage is up to the caller.
     *
     * @throws IllegalStateException if the job is finished
     */
    public void recordRecoveryAttempt() {
        if (isFinished()) {
            throw new IllegalStateException("Job already finished: " + id);
        }

        recoveryAttempts++;
        touch();
    }

    /**
     * Tells whether the job is unfinished and has had no activity since the cutoff.
     *
     * @param cutoff the time before which the last activity must lie
     */
    public boolean isStalled(final Instant cutoff) {
        return !isFinished() && updatedAt.isBefore(cutoff);
    }

    /**
     * Returns the stage the unfinished job is waiting for.
     *
     * @throws IllegalStateException if the job is finished
     */
    public IngestionStage currentStage() {
        if (isFinished()) {
            throw new IllegalStateException("Job already finished: " + id);
        }

        if (status == JobStatus.PENDING) {
            return IngestionStage.JOB_START;
        }

        if (!textExtracted) {
            return IngestionStage.TEXT_EXTRACTION;
        }

        return documentClassified ? IngestionStage.VECTOR_INDEXING : IngestionStage.DOCUMENT_CLASSIFICATION;
    }

    private void requireStarted() {
        if (status == JobStatus.PENDING) {
            throw new IllegalStateException("Job not started: " + id);
        }
    }

    private void touch() {
        updatedAt = Instant.now();
    }

    public boolean isFinished() {
        return status == JobStatus.COMPLETED || status == JobStatus.FAILED;
    }

    public IngestionJobId id() {
        return id;
    }

    public DocumentId documentId() {
        return documentId;
    }

    public KnowledgeBaseId knowledgeBaseId() {
        return knowledgeBaseId;
    }

    public JobStatus status() {
        return status;
    }

    public String error() {
        return error;
    }

    public boolean textExtracted() {
        return textExtracted;
    }

    public boolean documentClassified() {
        return documentClassified;
    }

    /**
     * Returns the time of the job's last state change or recovery attempt.
     */
    public Instant updatedAt() {
        return updatedAt;
    }

    public int recoveryAttempts() {
        return recoveryAttempts;
    }
}
