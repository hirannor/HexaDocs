package io.github.hirannor.hexadocs.domain.document;

import io.github.hirannor.hexadocs.domain.document.events.DocumentRegistered;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DocumentTest {

    private final DocumentId documentId = DocumentId.generate();
    private final KnowledgeBaseId knowledgeBaseId = KnowledgeBaseId.generate();

    @Test
    void registeredDocumentStartsAsGeneral() {
        final Document document = register();

        assertThat(document.documentType()).isEqualTo(DocumentType.GENERAL);
        assertThat(document.events()).singleElement().isInstanceOf(DocumentRegistered.class);
    }

    @Test
    void classifyAsRecordsTheTypeWithoutRaisingEvents() {
        final Document document = register();
        document.clearEvents();

        document.classifyAs(DocumentType.RECEIPT);

        assertThat(document.documentType()).isEqualTo(DocumentType.RECEIPT);
        assertThat(document.events()).isEmpty();
    }

    @Test
    void documentTypeIsRequired() {
        final Document document = register();

        assertThatThrownBy(() -> document.classifyAs(null)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> Document.empty().id(documentId).kbId(knowledgeBaseId).name("doc.pdf")
                .mediaType(DocumentMediaType.PDF).createDocument()).isInstanceOf(NullPointerException.class);
    }

    private Document register() {
        return Document.register(documentId, knowledgeBaseId, "doc.pdf", FileReference.of(documentId.asText()),
                DocumentLanguage.ENGLISH, DocumentMediaType.PDF);
    }
}
