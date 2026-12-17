package io.github.hirannor.hexadocs.application.document.service;

import io.github.hirannor.hexadocs.application.document.usecase.DocumentVectorIndexing;
import io.github.hirannor.hexadocs.application.document.usecase.IndexDocument;
import io.github.hirannor.hexadocs.application.document.usecase.ProcessDocument;
import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.document.DocumentType;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobId;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class DocumentProcessingStrategyTest {

    private final DocumentId documentId = DocumentId.generate();
    private final KnowledgeBaseId knowledgeBaseId = KnowledgeBaseId.generate();
    private final IngestionJobId jobId = IngestionJobId.generate();

    private DocumentVectorIndexing indexing;

    @BeforeEach
    void setUp() {
        indexing = mock(DocumentVectorIndexing.class);
    }

    @Test
    void generalStrategyIndexesTheDocument() {
        final GeneralDocumentProcessingStrategy strategy = new GeneralDocumentProcessingStrategy(indexing);

        strategy.process(ProcessDocument.issue(jobId, knowledgeBaseId, documentId));

        assertThat(strategy.documentType()).isEqualTo(DocumentType.GENERAL);
        assertIndexed();
    }

    @Test
    void receiptStrategyIndexesTheReceiptSoItStaysSearchable() {
        final ReceiptDocumentProcessingStrategy strategy = new ReceiptDocumentProcessingStrategy(indexing);

        strategy.process(ProcessDocument.issue(jobId, knowledgeBaseId, documentId));

        assertThat(strategy.documentType()).isEqualTo(DocumentType.RECEIPT);
        assertIndexed();
    }

    private void assertIndexed() {
        final ArgumentCaptor<IndexDocument> command = ArgumentCaptor.forClass(IndexDocument.class);
        verify(indexing).index(command.capture());
        assertThat(command.getValue().ingestionJobId()).isEqualTo(jobId);
        assertThat(command.getValue().knowledgeBaseId()).isEqualTo(knowledgeBaseId);
        assertThat(command.getValue().documentId()).isEqualTo(documentId);
    }
}
