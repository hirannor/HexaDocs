package io.github.hirannor.hexadocs.application.document.usecase;

/**
 * Provides the use case for classifying an ingested document by its extracted text.
 */
public interface DocumentClassifying {

    /**
     * Classifies the document and records its document type. Never throws: a failure is published as
     * {@code DocumentClassificationFailed}.
     *
     * @param command the document and ingestion job to classify
     */
    void classify(ClassifyDocument command);
}
