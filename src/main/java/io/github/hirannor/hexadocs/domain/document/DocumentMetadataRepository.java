package io.github.hirannor.hexadocs.domain.document;

import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;

import java.util.List;
import java.util.Optional;

/**
 * Stores and loads the metadata of {@link Document} aggregates: name, media type, knowledge base and document type.
 * The file itself and its extracted text are stored elsewhere.
 */
public interface DocumentMetadataRepository {

    /**
     * Stores a document's metadata, creating or updating it.
     *
     * @param document the document to store
     */
    void save(final Document document);

    /**
     * Finds a document by its identifier.
     *
     * @param id the document's identifier
     * @return the document, or empty if it does not exist
     */
    Optional<Document> findById(final DocumentId id);

    /**
     * Finds all documents of a knowledge base.
     *
     * @param knowledgeBaseId the knowledge base's identifier
     * @return the knowledge base's documents, empty if it has none
     */
    List<Document> findByKnowledgeBaseId(final KnowledgeBaseId knowledgeBaseId);

    /**
     * Checks whether a document exists.
     *
     * @param id the document's identifier
     * @return {@code true} if the document exists
     */
    boolean existsById(final DocumentId id);

    /**
     * Deletes a document's metadata. Does nothing if the document does not exist.
     *
     * @param id the document's identifier
     */
    void deleteById(final DocumentId id);

}
