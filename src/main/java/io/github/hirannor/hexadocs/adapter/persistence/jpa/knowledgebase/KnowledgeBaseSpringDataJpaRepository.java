package io.github.hirannor.hexadocs.adapter.persistence.jpa.knowledgebase;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.Repository;

import java.util.List;
import java.util.Optional;

public interface KnowledgeBaseSpringDataJpaRepository extends Repository<KnowledgeBaseEntity, Long> {
    void save(final KnowledgeBaseEntity knowledgeBase);

    Optional<KnowledgeBaseEntity> findByKnowledgeBaseId(final String id);

    /**
     * Loads a knowledge base with a row lock, waiting for a lock held by another transaction.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<KnowledgeBaseEntity> findForUpdateByKnowledgeBaseId(final String id);

    List<KnowledgeBaseEntity> findAll();

}
