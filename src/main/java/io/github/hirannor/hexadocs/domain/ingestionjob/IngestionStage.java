package io.github.hirannor.hexadocs.domain.ingestionjob;

/**
 * The pipeline stage an unfinished ingestion job is waiting for. Derived from the job's status and recorded progress.
 */
public enum IngestionStage {
    /**
     * The job exists but has not been started.
     */
    JOB_START,
    /**
     * The job has started, and its text has not been extracted yet.
     */
    TEXT_EXTRACTION,
    /**
     * The text has been extracted, and the document has not been classified yet.
     */
    DOCUMENT_CLASSIFICATION,
    /**
     * The document has been classified, and the vector index has not been built yet.
     */
    VECTOR_INDEXING
}
