package io.github.hirannor.hexadocs.application.ingestionjob.usecase;

import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobId;

/**
 * Provides the use case for recording the progress of an ingestion job through its stages.
 */
public interface IngestionJobProgressRecording {

    /**
     * Records that the job's text extraction has succeeded. Idempotent.
     *
     * @param jobId the identifier of the ingestion job
     */
    void markTextExtracted(final IngestionJobId jobId);
}
