package io.github.hirannor.hexadocs.application.document.service.processing;

import io.github.hirannor.hexadocs.application.document.service.indexing.DocumentVectorIndexer;
import io.github.hirannor.hexadocs.application.document.usecase.IndexDocument;
import io.github.hirannor.hexadocs.application.document.usecase.ProcessDocument;
import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.document.DocumentType;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobId;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;
import io.github.hirannor.hexadocs.infrastructure.messaging.MessagePublisher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class DocumentProcessingStrategyTest {

    private final DocumentId documentId = DocumentId.generate();
    private final KnowledgeBaseId knowledgeBaseId = KnowledgeBaseId.generate();
    private final IngestionJobId jobId = IngestionJobId.generate();

    private DocumentVectorIndexer indexer;

    @BeforeEach
    void setUp() {
        indexer = mock(DocumentVectorIndexer.class);
    }

    @Test
    void generalStrategyRunsTheIndexingStageDirectly() {
        final GeneralDocumentProcessingStrategy strategy = new GeneralDocumentProcessingStrategy(indexer);

        strategy.process(ProcessDocument.issue(jobId, knowledgeBaseId, documentId));

        assertThat(strategy.documentType()).isEqualTo(DocumentType.GENERAL);
        assertIndexed();
    }

    @Test
    void receiptStrategyHandsTheReceiptOverByEventInsteadOfIndexingItDirectly() {
        final MessagePublisher messages = mock(MessagePublisher.class);
        final ReceiptDocumentProcessingStrategy strategy = new ReceiptDocumentProcessingStrategy(messages);

        strategy.process(ProcessDocument.issue(jobId, knowledgeBaseId, documentId));

        assertThat(strategy.documentType()).isEqualTo(DocumentType.RECEIPT);
        final ArgumentCaptor<ReceiptProcessingRequested> event =
                ArgumentCaptor.forClass(ReceiptProcessingRequested.class);
        verify(messages).publish(event.capture());
        assertThat(event.getValue().ingestionJobId()).isEqualTo(jobId);
        assertThat(event.getValue().knowledgeBaseId()).isEqualTo(knowledgeBaseId);
        assertThat(event.getValue().documentId()).isEqualTo(documentId);
        verifyNoInteractions(indexer);
    }

    private void assertIndexed() {
        final ArgumentCaptor<IndexDocument> command = ArgumentCaptor.forClass(IndexDocument.class);
        verify(indexer).index(command.capture());
        assertThat(command.getValue().ingestionJobId()).isEqualTo(jobId);
        assertThat(command.getValue().knowledgeBaseId()).isEqualTo(knowledgeBaseId);
        assertThat(command.getValue().documentId()).isEqualTo(documentId);
    }
}
