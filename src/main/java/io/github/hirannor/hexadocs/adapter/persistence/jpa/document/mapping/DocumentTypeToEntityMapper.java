package io.github.hirannor.hexadocs.adapter.persistence.jpa.document.mapping;

import io.github.hirannor.hexadocs.adapter.persistence.jpa.document.DocumentTypeEntity;
import io.github.hirannor.hexadocs.domain.document.DocumentType;

import java.util.function.Function;

public class DocumentTypeToEntityMapper implements Function<DocumentType, DocumentTypeEntity> {
    public DocumentTypeToEntityMapper() {
    }

    @Override
    public DocumentTypeEntity apply(final DocumentType domain) {
        if (domain == null) return null;

        return switch (domain) {
            case GENERAL -> DocumentTypeEntity.GENERAL;
            case RECEIPT -> DocumentTypeEntity.RECEIPT;
        };
    }
}
