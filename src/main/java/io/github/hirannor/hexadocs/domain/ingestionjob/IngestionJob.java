package io.github.hirannor.hexadocs.domain.ingestionjob;

import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;
import io.github.hirannor.hexadocs.infrastructure.aggregate.AggregateRoot;

import java.util.Objects;

public class IngestionJob extends AggregateRoot {

    private final IngestionJobId id;
    private final DocumentId documentId;
    private final KnowledgeBaseId knowledgeBaseId;

    private String error;
    private JobStatus status;
    private boolean textExtracted;

    IngestionJob(final IngestionJobId id, final DocumentId documentId, final KnowledgeBaseId knowledgeBaseId,
                 final JobStatus status, final String error, final boolean textExtracted) {
        this.id = Objects.requireNonNull(id);
        this.documentId = Objects.requireNonNull(documentId);
        this.knowledgeBaseId = Objects.requireNonNull(knowledgeBaseId);
        this.status = Objects.requireNonNull(status);
        this.error = error;
        this.textExtracted = textExtracted;
    }

    public static IngestionJobBuilder empty() {
        return new IngestionJobBuilder();
    }

    public static IngestionJob create(StartIngestionJob command) {
        return new IngestionJobBuilder().id(IngestionJobId.generate()).documentId(command.documentId())
                .kbId(command.knowledgeBaseId()).status(JobStatus.PENDING).create();
    }

    public void start() {
        if (status != JobStatus.PENDING) {
            throw new IllegalStateException("Job already started or finished: " + id);
        }

        status = JobStatus.RUNNING;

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

        textExtracted = true;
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
    }

    private void requireStarted() {
        if (status == JobStatus.PENDING) {
            throw new IllegalStateException("Job not started: " + id);
        }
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
}