package io.github.hirannor.hexadocs.domain.document;

import io.github.hirannor.hexadocs.domain.document.events.DocumentRegistered;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;
import io.github.hirannor.hexadocs.infrastructure.aggregate.AggregateRoot;

import java.util.Objects;

public class Document extends AggregateRoot {
    private final DocumentId id;
    private final KnowledgeBaseId knowledgeBaseId;
    private final FileReference fileReference;
    private final DocumentLanguage language;
    private final DocumentMediaType mediaType;

    private final String name;

    private DocumentType documentType;

    public Document(final DocumentId id, final KnowledgeBaseId kbId, final String name,
                    final FileReference fileReference, final DocumentLanguage language,
                    final DocumentMediaType mediaType, final DocumentType documentType) {
        this.id = Objects.requireNonNull(id);
        this.knowledgeBaseId = Objects.requireNonNull(kbId);
        this.name = Objects.requireNonNull(name);
        this.fileReference = fileReference;
        this.language = language;
        this.mediaType = Objects.requireNonNull(mediaType);
        this.documentType = Objects.requireNonNull(documentType);
    }

    public static DocumentBuilder empty() {
        return new DocumentBuilder();
    }

    /**
     * Registers an uploaded document. It starts as {@link DocumentType#GENERAL} until it is classified.
     */
    public static Document register(final DocumentId documentId, final KnowledgeBaseId kbId, final String name,
                                    final FileReference fileReference, final DocumentLanguage language,
                                    final DocumentMediaType mediaType) {
        final Document document = new DocumentBuilder().id(documentId).kbId(kbId).name(name)
                .fileReference(fileReference).language(language).mediaType(mediaType)
                .documentType(DocumentType.GENERAL).createDocument();

        document.addEvent(DocumentRegistered.record(document.id, document.knowledgeBaseId, document.name));

        return document;
    }

    /**
     * Records the document type determined from the document's content.
     */
    public void classifyAs(final DocumentType documentType) {
        this.documentType = Objects.requireNonNull(documentType);
    }

    public DocumentId id() {
        return id;
    }

    public KnowledgeBaseId knowledgeBaseId() {
        return knowledgeBaseId;
    }

    public String name() {
        return name;
    }

    public FileReference fileReference() {
        return fileReference;
    }

    public DocumentLanguage language() {
        return language;
    }

    public DocumentMediaType mediaType() {
        return mediaType;
    }

    public DocumentType documentType() {
        return documentType;
    }
}
