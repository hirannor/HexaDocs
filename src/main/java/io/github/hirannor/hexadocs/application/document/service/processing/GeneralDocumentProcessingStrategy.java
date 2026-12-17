package io.github.hirannor.hexadocs.application.document.service.processing;

import io.github.hirannor.hexadocs.application.document.service.indexing.DocumentVectorIndexer;
import io.github.hirannor.hexadocs.application.document.usecase.IndexDocument;
import io.github.hirannor.hexadocs.application.document.usecase.ProcessDocument;
import io.github.hirannor.hexadocs.domain.document.DocumentType;
import org.springframework.stereotype.Component;

/**
 * Processes {@link DocumentType#GENERAL} documents with the existing RAG pipeline: chunking, embedding and vector
 * indexing, unchanged. Runs the indexing stage ({@link DocumentVectorIndexer}) directly rather than through a use
 * case.
 */
@Component
class GeneralDocumentProcessingStrategy implements DocumentProcessingStrategy {

    private final DocumentVectorIndexer indexer;

    GeneralDocumentProcessingStrategy(final DocumentVectorIndexer indexer) {
        this.indexer = indexer;
    }

    @Override
    public DocumentType documentType() {
        return DocumentType.GENERAL;
    }

    @Override
    public void process(final ProcessDocument command) {
        indexer.index(IndexDocument.issue(command.ingestionJobId(), command.knowledgeBaseId(), command.documentId()));
    }
}
