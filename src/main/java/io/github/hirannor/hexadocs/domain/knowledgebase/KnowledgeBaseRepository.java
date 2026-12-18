package io.github.hirannor.hexadocs.domain.knowledgebase;

import java.util.List;
import java.util.Optional;

/**
 * Stores and loads {@link KnowledgeBase} aggregates, the collections that documents are uploaded to and questions are
 * asked against.
 */
public interface KnowledgeBaseRepository {

    /**
     * Stores a knowledge base, creating or updating it.
     *
     * @param knowledgeBase the knowledge base to store
     */
    void save(final KnowledgeBase knowledgeBase);

    /**
     * Finds a knowledge base by its identifier.
     *
     * @param id the knowledge base's identifier
     * @return the knowledge base, or empty if it does not exist
     */
    Optional<KnowledgeBase> findById(final KnowledgeBaseId id);

    /**
     * Finds a knowledge base by its identifier and locks its row until the surrounding transaction ends, waiting for
     * a lock held by another transaction. Serializes work that must see everything committed in the knowledge base
     * before it, such as receipt duplicate detection. Must be called inside a transaction.
     *
     * @param id the knowledge base's identifier
     * @return the locked knowledge base, or empty if it does not exist
     */
    Optional<KnowledgeBase> findByIdForUpdate(final KnowledgeBaseId id);

    /**
     * Finds all knowledge bases.
     *
     * @return all knowledge bases, empty if there are none
     */
    List<KnowledgeBase> findAll();

}
