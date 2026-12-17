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

    /**
     * Records that the job's document classification has succeeded. Locks the job row first and decides on its latest
     * committed state, so the caller applies a classification result only when this returns {@code true}.
     *
     * @param jobId the identifier of the ingestion job
     * @return {@code true} if the classification was recorded now; {@code false} if the job is finished or its
     * classification was already recorded, so the caller's result is late or a duplicate
     */
    boolean markDocumentClassified(final IngestionJobId jobId);
}
