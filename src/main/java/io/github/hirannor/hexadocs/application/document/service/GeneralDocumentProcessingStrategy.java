package io.github.hirannor.hexadocs.application.document.service;

import io.github.hirannor.hexadocs.application.document.usecase.DocumentVectorIndexing;
import io.github.hirannor.hexadocs.application.document.usecase.IndexDocument;
import io.github.hirannor.hexadocs.application.document.usecase.ProcessDocument;
import io.github.hirannor.hexadocs.domain.document.DocumentType;
import org.springframework.stereotype.Component;

/**
 * Processes {@link DocumentType#GENERAL} documents with the existing RAG pipeline: chunking, embedding and vector
 * indexing, unchanged.
 */
@Component
class GeneralDocumentProcessingStrategy implements DocumentProcessingStrategy {

    private final DocumentVectorIndexing documentVectorIndexing;

    GeneralDocumentProcessingStrategy(final DocumentVectorIndexing documentVectorIndexing) {
        this.documentVectorIndexing = documentVectorIndexing;
    }

    @Override
    public DocumentType documentType() {
        return DocumentType.GENERAL;
    }

    @Override
    public void process(final ProcessDocument command) {
        documentVectorIndexing.index(
                IndexDocument.issue(command.ingestionJobId(), command.knowledgeBaseId(), command.documentId()));
    }
}
