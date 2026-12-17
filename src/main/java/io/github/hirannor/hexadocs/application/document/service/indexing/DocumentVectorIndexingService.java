package io.github.hirannor.hexadocs.application.document.service.indexing;

import io.github.hirannor.hexadocs.application.document.usecase.DocumentVectorIndexing;
import io.github.hirannor.hexadocs.application.document.usecase.IndexDocument;
import org.springframework.stereotype.Service;

/**
 * The vector indexing use case, for pipeline event handlers (receipts are indexed after their structured data is
 * stored). The stage itself is {@link DocumentVectorIndexer}, which the document context's own processing uses
 * directly.
 */
@Service
class DocumentVectorIndexingService implements DocumentVectorIndexing {

    private final DocumentVectorIndexer indexer;

    DocumentVectorIndexingService(final DocumentVectorIndexer indexer) {
        this.indexer = indexer;
    }

    @Override
    public void index(final IndexDocument command) {
        indexer.index(command);
    }
}
