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
     * The document has been classified and is processed by its document type: structured data extraction where the
     * type has one (for example receipts), then vector indexing unless that type's indexing is disabled. Re-driven
     * with the classification's success event, so the job needs no knowledge of the document type.
     */
    VECTOR_INDEXING
}
