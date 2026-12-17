package io.github.hirannor.hexadocs.application.document.usecase;

/**
 * Provides the use case for processing a classified document with the strategy of its document type.
 */
public interface DocumentProcessing {

    /**
     * Selects the processing strategy by the document's recorded document type and runs it. Never throws: a failure
     * to select or run the strategy is published as {@code DocumentProcessingFailed}, and a failure inside the
     * strategy's own stage as that stage's failure event.
     *
     * @param command the classified document and its ingestion job
     */
    void process(ProcessDocument command);
}
