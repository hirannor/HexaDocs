package io.github.hirannor.hexadocs.adapter.persistence.jpa.knowledgebase;

import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBase;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class JpaKnowledgeBaseRepositoryTest {

    private KnowledgeBaseSpringDataJpaRepository knowledgeBases;
    private JpaKnowledgeBaseRepository repository;

    @BeforeEach
    void setUp() {
        knowledgeBases = mock(KnowledgeBaseSpringDataJpaRepository.class);
        repository = new JpaKnowledgeBaseRepository(knowledgeBases);
    }

    @Test
    void findByIdForUpdateUsesTheLockingQueryAndMapsTheKnowledgeBase() {
        final KnowledgeBaseId id = KnowledgeBaseId.generate();
        final KnowledgeBaseEntity entity = new KnowledgeBaseEntity();
        entity.setId(7L);
        entity.setKnowledgeBaseId(id.asText());
        entity.setName("Receipts");
        when(knowledgeBases.findForUpdateByKnowledgeBaseId(id.asText())).thenReturn(Optional.of(entity));

        final KnowledgeBase knowledgeBase = repository.findByIdForUpdate(id).orElseThrow();

        assertThat(knowledgeBase.id()).isEqualTo(id);
        assertThat(knowledgeBase.name()).isEqualTo("Receipts");
        verify(knowledgeBases, never()).findByKnowledgeBaseId(anyString());
    }

    @Test
    void findByIdForUpdateIsEmptyForAnUnknownKnowledgeBase() {
        final KnowledgeBaseId id = KnowledgeBaseId.generate();
        when(knowledgeBases.findForUpdateByKnowledgeBaseId(id.asText())).thenReturn(Optional.empty());

        assertThat(repository.findByIdForUpdate(id)).isEmpty();
    }
}
