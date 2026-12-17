package io.github.hirannor.hexadocs.adapter.persistence.jpa.document;

import io.github.hirannor.hexadocs.domain.document.Document;
import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.document.DocumentLanguage;
import io.github.hirannor.hexadocs.domain.document.DocumentMediaType;
import io.github.hirannor.hexadocs.domain.document.DocumentType;
import io.github.hirannor.hexadocs.domain.document.FileReference;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class JpaDocumentMetadataRepositoryTest {

    private static final Instant CREATED_AT = Instant.parse("2026-12-16T10:00:00Z");

    private final DocumentId documentId = DocumentId.generate();
    private final KnowledgeBaseId knowledgeBaseId = KnowledgeBaseId.generate();

    private DocumentMetadataSpringDataJpaRepository documentMetadata;
    private JpaDocumentMetadataRepository repository;

    @BeforeEach
    void setUp() {
        documentMetadata = mock(DocumentMetadataSpringDataJpaRepository.class);
        repository = new JpaDocumentMetadataRepository(documentMetadata);
    }

    @Test
    void saveOfNewDocumentInsertsItAsGeneralWithCreatedAt() {
        when(documentMetadata.findByDocumentId(documentId.asText())).thenReturn(Optional.empty());

        repository.save(Document.register(documentId, knowledgeBaseId, "doc.pdf", FileReference.of("ref"),
                DocumentLanguage.ENGLISH, DocumentMediaType.PDF));

        final ArgumentCaptor<DocumentEntity> saved = ArgumentCaptor.forClass(DocumentEntity.class);
        verify(documentMetadata).save(saved.capture());
        assertThat(saved.getValue().getId()).isNull();
        assertThat(saved.getValue().getDocumentId()).isEqualTo(documentId.asText());
        assertThat(saved.getValue().getDocumentType()).isEqualTo(DocumentTypeEntity.GENERAL);
        assertThat(saved.getValue().getMediaType()).isEqualTo("application/pdf");
        assertThat(saved.getValue().getCreatedAt()).isNotNull();
    }

    @Test
    void saveOfExistingDocumentUpdatesItsRowAndKeepsCreatedAt() {
        final DocumentEntity existing = entity(DocumentTypeEntity.GENERAL);
        when(documentMetadata.findByDocumentId(documentId.asText())).thenReturn(Optional.of(existing));
        final Document document = repository.findById(documentId).orElseThrow();

        document.classifyAs(DocumentType.RECEIPT);
        repository.save(document);

        verify(documentMetadata).save(existing);
        assertThat(existing.getId()).isEqualTo(7L);
        assertThat(existing.getDocumentType()).isEqualTo(DocumentTypeEntity.RECEIPT);
        assertThat(existing.getCreatedAt()).isEqualTo(CREATED_AT);
        assertThat(existing.getName()).isEqualTo("receipt.png");
    }

    @Test
    void findByIdMapsTheDocumentType() {
        when(documentMetadata.findByDocumentId(documentId.asText()))
                .thenReturn(Optional.of(entity(DocumentTypeEntity.RECEIPT)));

        final Document document = repository.findById(documentId).orElseThrow();

        assertThat(document.documentType()).isEqualTo(DocumentType.RECEIPT);
        assertThat(document.mediaType()).isEqualTo(DocumentMediaType.of("image/png"));
    }

    private DocumentEntity entity(final DocumentTypeEntity documentType) {
        final DocumentEntity entity = new DocumentEntity();
        entity.setId(7L);
        entity.setDocumentId(documentId.asText());
        entity.setKnowledgeBaseId(knowledgeBaseId.asText());
        entity.setName("receipt.png");
        entity.setFileReference(documentId.asText());
        entity.setLanguage(DocumentLanguageEntity.ENGLISH);
        entity.setMediaType("image/png");
        entity.setDocumentType(documentType);
        entity.setCreatedAt(CREATED_AT);
        return entity;
    }
}
