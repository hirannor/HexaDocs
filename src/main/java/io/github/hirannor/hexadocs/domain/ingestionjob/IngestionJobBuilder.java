package io.github.hirannor.hexadocs.domain.ingestionjob;

import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;

import java.time.Instant;

public class IngestionJobBuilder {
    private IngestionJobId id;
    private DocumentId documentId;
    private KnowledgeBaseId knowledgeBaseId;
    private JobStatus status;
    private String error;
    private boolean textExtracted;
    private boolean documentClassified;
    private boolean structuredDataStored;
    private Instant updatedAt;
    private int recoveryAttempts;

    public IngestionJobBuilder id(final IngestionJobId id) {
        this.id = id;
        return this;
    }

    public IngestionJobBuilder documentId(final DocumentId documentId) {
        this.documentId = documentId;
        return this;
    }

    public IngestionJobBuilder kbId(final KnowledgeBaseId knowledgeBaseId) {
        this.knowledgeBaseId = knowledgeBaseId;
        return this;
    }

    public IngestionJobBuilder status(final JobStatus status) {
        this.status = status;
        return this;
    }

    public IngestionJobBuilder error(final String error) {
        this.error = error;
        return this;
    }

    public IngestionJobBuilder textExtracted(final boolean textExtracted) {
        this.textExtracted = textExtracted;
        return this;
    }

    public IngestionJobBuilder documentClassified(final boolean documentClassified) {
        this.documentClassified = documentClassified;
        return this;
    }

    public IngestionJobBuilder structuredDataStored(final boolean structuredDataStored) {
        this.structuredDataStored = structuredDataStored;
        return this;
    }

    public IngestionJobBuilder updatedAt(final Instant updatedAt) {
        this.updatedAt = updatedAt;
        return this;
    }

    public IngestionJobBuilder recoveryAttempts(final int recoveryAttempts) {
        this.recoveryAttempts = recoveryAttempts;
        return this;
    }

    public IngestionJob create() {
        return new IngestionJob(id, documentId, knowledgeBaseId, status, error, textExtracted, documentClassified,
                structuredDataStored, updatedAt, recoveryAttempts);
    }
}
