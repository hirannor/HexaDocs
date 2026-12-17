package io.github.hirannor.hexadocs.adapter.persistence.jpa.document.mapping;

import io.github.hirannor.hexadocs.adapter.persistence.jpa.document.DocumentEntity;
import io.github.hirannor.hexadocs.adapter.persistence.jpa.document.DocumentLanguageEntity;
import io.github.hirannor.hexadocs.adapter.persistence.jpa.document.DocumentTypeEntity;
import io.github.hirannor.hexadocs.domain.document.Document;
import io.github.hirannor.hexadocs.domain.document.DocumentLanguage;
import io.github.hirannor.hexadocs.domain.document.DocumentType;

import java.time.Instant;
import java.util.function.Function;

/**
 * Applies a document's state to a new or an existing entity, so a saved document updates its row instead of
 * inserting another.
 */
public class DocumentModeller {

    private final Document domain;
    private final Function<DocumentLanguage, DocumentLanguageEntity> mapLanguage;
    private final Function<DocumentType, DocumentTypeEntity> mapDocumentType;

    private DocumentModeller(final Document domain) {
        this.domain = domain;
        this.mapLanguage = new DocumentLanguageToEntityMapper();
        this.mapDocumentType = new DocumentTypeToEntityMapper();
    }

    public static DocumentModeller applyChangesFrom(final Document domain) {
        return new DocumentModeller(domain);
    }

    public DocumentEntity to(final DocumentEntity entity) {
        if (entity == null) return null;

        entity.setName(domain.name());
        entity.setDocumentId(domain.id().asText());
        entity.setKnowledgeBaseId(domain.knowledgeBaseId().asText());
        entity.setFileReference(domain.fileReference().value());
        entity.setLanguage(mapLanguage.apply(domain.language()));
        entity.setMediaType(domain.mediaType().value());
        entity.setDocumentType(mapDocumentType.apply(domain.documentType()));

        // Set once on insert.
        if (entity.getCreatedAt() == null) {
            entity.setCreatedAt(Instant.now());
        }

        return entity;
    }
}
