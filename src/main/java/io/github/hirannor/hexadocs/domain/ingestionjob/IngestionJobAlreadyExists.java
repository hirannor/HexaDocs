package io.github.hirannor.hexadocs.domain.ingestionjob;

import io.github.hirannor.hexadocs.domain.document.DocumentId;

public class IngestionJobAlreadyExists extends RuntimeException {

    private final DocumentId documentId;
    private final IngestionJobId ingestionJobId;
    private final JobStatus status;

    public IngestionJobAlreadyExists(final IngestionJob existing) {
        super("Ingestion job already exists for document: " + existing.documentId().asText());
        this.documentId = existing.documentId();
        this.ingestionJobId = existing.id();
        this.status = existing.status();
    }

    public DocumentId documentId() {
        return documentId;
    }

    public IngestionJobId ingestionJobId() {
        return ingestionJobId;
    }

    public JobStatus status() {
        return status;
    }
}
