package io.github.hirannor.hexadocs.application.document.port.classification;

import io.github.hirannor.hexadocs.domain.document.DocumentType;

/**
 * Classifies documents into supported document types from their extracted text.
 */
public interface DocumentClassifier {

    /**
     * Classifies a document by its extracted text.
     *
     * @param text the document's extracted text
     * @return the document type; {@link DocumentType#GENERAL} when the classification is invalid or uncertain
     * @throws RuntimeException if the classifier cannot be reached or fails, so the caller can fail the stage
     */
    DocumentType classify(final String text);
}
