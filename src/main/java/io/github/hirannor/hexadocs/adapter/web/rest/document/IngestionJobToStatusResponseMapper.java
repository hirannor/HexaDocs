package io.github.hirannor.hexadocs.adapter.web.rest.document;

import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJob;

import java.util.Optional;
import java.util.function.Function;

/**
 * Maps a document's ingestion job to its public progress. A document without a job yet is QUEUED: the job is created
 * asynchronously after the upload.
 */
class IngestionJobToStatusResponseMapper
        implements Function<Optional<IngestionJob>, DocumentIngestionStatusResponse> {

    private final DocumentId documentId;

    IngestionJobToStatusResponseMapper(final DocumentId documentId) {
        this.documentId = documentId;
    }

    @Override
    public DocumentIngestionStatusResponse apply(final Optional<IngestionJob> job) {
        final String id = documentId.asText();

        if (job.isEmpty()) {
            return new DocumentIngestionStatusResponse(id, "QUEUED", false, null);
        }

        final IngestionJob found = job.get();

        return switch (found.status()) {
            case PENDING -> new DocumentIngestionStatusResponse(id, "QUEUED", false, null);
            case RUNNING -> new DocumentIngestionStatusResponse(id,
                    found.textExtracted() ? "INDEXING" : "EXTRACTING", false, null);
            case COMPLETED -> new DocumentIngestionStatusResponse(id, "COMPLETED", true, null);
            case FAILED -> new DocumentIngestionStatusResponse(id, "FAILED", true, found.error());
        };
    }
}
