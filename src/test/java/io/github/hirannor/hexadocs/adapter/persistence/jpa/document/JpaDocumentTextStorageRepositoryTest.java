package io.github.hirannor.hexadocs.adapter.persistence.jpa.document;

import io.github.hirannor.hexadocs.application.document.port.extraction.ExtractedPage;
import io.github.hirannor.hexadocs.application.document.port.extraction.ExtractionMethod;
import io.github.hirannor.hexadocs.domain.document.DocumentId;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;

class JpaDocumentTextStorageRepositoryTest {

    @Test
    void saveReplacesExistingPagesSoReExtractionIsIdempotent() {
        final DocumentTextSpringDataJpaRepository documentTexts = mock(DocumentTextSpringDataJpaRepository.class);
        final JpaDocumentTextStorageRepository repository = new JpaDocumentTextStorageRepository(documentTexts);
        final DocumentId documentId = DocumentId.generate();
        final List<ExtractedPage> pages = List.of(new ExtractedPage(1, "page one", ExtractionMethod.TEXT_LAYER));

        repository.save(documentId, pages);
        repository.save(documentId, pages);

        final InOrder order = inOrder(documentTexts);
        order.verify(documentTexts).deleteByDocumentId(documentId.asText());
        order.verify(documentTexts).saveAll(any());
        order.verify(documentTexts).deleteByDocumentId(documentId.asText());
        order.verify(documentTexts).saveAll(any());
    }
}
