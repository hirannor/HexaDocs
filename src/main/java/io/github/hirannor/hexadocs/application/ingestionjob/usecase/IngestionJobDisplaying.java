package io.github.hirannor.hexadocs.application.ingestionjob.usecase;

import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJob;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobId;

import java.util.Optional;

/**
 * Provides the use case for looking up ingestion jobs.
 */
public interface IngestionJobDisplaying {

    /**
     * Looks up an ingestion job by its identifier.
     *
     * @param jobId the identifier of the ingestion job
     * @return the ingestion job, or empty if it does not exist (yet)
     */
    Optional<IngestionJob> displayBy(final IngestionJobId jobId);

    /**
     * Looks up the ingestion job of a document.
     *
     * @param documentId the identifier of the document
     * @return the ingestion job, or empty if it has not been created yet (it is created asynchronously after upload)
     */
    Optional<IngestionJob> displayByDocumentId(final DocumentId documentId);
}
