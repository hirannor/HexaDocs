package io.github.hirannor.hexadocs.application.document.port.storage.knowledge;

import io.github.hirannor.hexadocs.domain.document.DocumentId;

import java.util.List;
import java.util.Set;

/**
 * Provides access to the knowledge store used for vector-based retrieval.
 */
public interface KnowledgeStore {

    /**
     * Stores vectorized documents in the knowledge store.
     *
     * @param documents the vector documents to store
     */
    void store(final List<VectorDocument> documents);

    /**
     * Removes the document's vectors that are not part of its current chunk set, for example the trailing chunks
     * left behind when a re-index produces fewer chunks than before.
     *
     * @param documentId the identifier of the document
     * @param currentIds the identifiers of the vectors to keep
     */
    void removeObsolete(final DocumentId documentId, final Set<String> currentIds);


    /**
     * Searches the knowledge store for documents relevant to the specified query.
     *
     * @param query the vector search query
     * @return the matching vector search results
     */
    List<VectorSearchResult> search(final VectorQuery query);

}
