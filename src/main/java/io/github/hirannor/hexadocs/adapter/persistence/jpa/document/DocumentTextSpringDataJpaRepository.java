package io.github.hirannor.hexadocs.adapter.persistence.jpa.document;

import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface DocumentTextSpringDataJpaRepository extends Repository<DocumentTextEntity, Long> {
    List<DocumentTextEntity> findAllByDocumentIdOrderByPageNumberAsc(String documentId);

    /**
     * Bulk delete, executed immediately. A derived {@code deleteBy} would queue entity deletions, which Hibernate
     * flushes after the inserts of a re-extraction and so violates {@code UK_DOCUMENT_TEXT_DOCUMENT_PAGE}.
     */
    @Modifying
    @Query("DELETE FROM DocumentTextEntity t WHERE t.documentId = :documentId")
    void deleteByDocumentId(@Param("documentId") String documentId);

    void saveAll(Iterable<DocumentTextEntity> entities);
}