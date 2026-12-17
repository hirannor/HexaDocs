package io.github.hirannor.hexadocs.application.document.service.processing;

import io.github.hirannor.hexadocs.application.document.usecase.ProcessDocument;
import io.github.hirannor.hexadocs.domain.document.DocumentType;

/**
 * Processes a classified document of one {@link DocumentType}. {@link DocumentProcessingService} requires exactly one
 * strategy per document type, so supporting a new type means adding a strategy, not changing the pipeline.
 * <p>
 * A strategy runs inside the ingestion pipeline: every path it starts must end in the job's completion or failure,
 * and it must tolerate being run more than once for the same job (redelivery, stall recovery).
 */
interface DocumentProcessingStrategy {

    DocumentType documentType();

    void process(ProcessDocument command);
}
