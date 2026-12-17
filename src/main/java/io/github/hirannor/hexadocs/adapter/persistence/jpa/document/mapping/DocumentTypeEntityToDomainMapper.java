package io.github.hirannor.hexadocs.adapter.persistence.jpa.document.mapping;

import io.github.hirannor.hexadocs.adapter.persistence.jpa.document.DocumentTypeEntity;
import io.github.hirannor.hexadocs.domain.document.DocumentType;

import java.util.function.Function;

public class DocumentTypeEntityToDomainMapper implements Function<DocumentTypeEntity, DocumentType> {
    public DocumentTypeEntityToDomainMapper() {
    }

    @Override
    public DocumentType apply(final DocumentTypeEntity entity) {
        if (entity == null) return null;

        return switch (entity) {
            case GENERAL -> DocumentType.GENERAL;
            case RECEIPT -> DocumentType.RECEIPT;
        };
    }
}
