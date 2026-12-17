package io.github.hirannor.hexadocs.application.document.service.processing;

import io.github.hirannor.hexadocs.application.document.usecase.ProcessDocument;
import io.github.hirannor.hexadocs.domain.document.Document;
import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.document.DocumentLanguage;
import io.github.hirannor.hexadocs.domain.document.DocumentMediaType;
import io.github.hirannor.hexadocs.domain.document.DocumentMetadataRepository;
import io.github.hirannor.hexadocs.domain.document.DocumentType;
import io.github.hirannor.hexadocs.domain.document.FileReference;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobId;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;
import io.github.hirannor.hexadocs.infrastructure.messaging.MessagePublisher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class DocumentProcessingServiceTest {

    private final DocumentId documentId = DocumentId.generate();
    private final KnowledgeBaseId knowledgeBaseId = KnowledgeBaseId.generate();
    private final IngestionJobId jobId = IngestionJobId.generate();

    private DocumentMetadataRepository documents;
    private MessagePublisher messages;
    private DocumentProcessingStrategy general;
    private DocumentProcessingStrategy receipt;
    private DocumentProcessingService service;

    @BeforeEach
    void setUp() {
        documents = mock(DocumentMetadataRepository.class);
        messages = mock(MessagePublisher.class);
        general = strategy(DocumentType.GENERAL);
        receipt = strategy(DocumentType.RECEIPT);

        service = new DocumentProcessingService(documents, messages, List.of(general, receipt));
    }

    @Test
    void generalDocumentIsProcessedByTheGeneralStrategy() {
        givenDocument(DocumentType.GENERAL);
        final ProcessDocument command = command();

        service.process(command);

        verify(general).process(command);
        verify(receipt, never()).process(any());
        verifyNoInteractions(messages);
    }

    @Test
    void receiptIsProcessedByTheReceiptStrategy() {
        givenDocument(DocumentType.RECEIPT);
        final ProcessDocument command = command();

        service.process(command);

        verify(receipt).process(command);
        verify(general, never()).process(any());
        verifyNoInteractions(messages);
    }

    @Test
    void missingDocumentPublishesProcessingFailed() {
        when(documents.findById(documentId)).thenReturn(Optional.empty());

        assertThatCode(() -> service.process(command())).doesNotThrowAnyException();

        final DocumentProcessingFailed failed = publishedFailure();
        assertThat(failed.ingestionJobId()).isEqualTo(jobId);
        assertThat(failed.error()).startsWith("Document not found");
        verify(general, never()).process(any());
        verify(receipt, never()).process(any());
    }

    @Test
    void strategyFailurePublishesProcessingFailedWithItsMessage() {
        givenDocument(DocumentType.RECEIPT);
        doThrow(new IllegalStateException("receipt branch broken")).when(receipt).process(any());

        assertThatCode(() -> service.process(command())).doesNotThrowAnyException();

        final DocumentProcessingFailed failed = publishedFailure();
        assertThat(failed.ingestionJobId()).isEqualTo(jobId);
        assertThat(failed.error()).isEqualTo("receipt branch broken");
    }

    @Test
    void everyDocumentTypeRequiresAStrategy() {
        final List<DocumentProcessingStrategy> onlyGeneral = List.of(strategy(DocumentType.GENERAL));

        assertThatThrownBy(() -> new DocumentProcessingService(documents, messages, onlyGeneral))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("No document processing strategy registered for document types: [RECEIPT]");
    }

    @Test
    void rejectsTwoStrategiesForTheSameDocumentType() {
        final List<DocumentProcessingStrategy> strategies = List.of(strategy(DocumentType.GENERAL),
                strategy(DocumentType.RECEIPT), strategy(DocumentType.RECEIPT));

        assertThatThrownBy(() -> new DocumentProcessingService(documents, messages, strategies))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageStartingWith("Document type RECEIPT is handled by both");
    }

    @Test
    void rejectsStrategyWithoutDocumentType() {
        final List<DocumentProcessingStrategy> strategies = List.of(strategy(DocumentType.GENERAL),
                strategy(DocumentType.RECEIPT), strategy(null));

        assertThatThrownBy(() -> new DocumentProcessingService(documents, messages, strategies))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageStartingWith("Document processing strategy handles no document type");
    }

    private DocumentProcessingFailed publishedFailure() {
        final ArgumentCaptor<DocumentProcessingFailed> failed = ArgumentCaptor.forClass(DocumentProcessingFailed.class);
        verify(messages).publish(failed.capture());
        return failed.getValue();
    }

    private void givenDocument(final DocumentType documentType) {
        final Document document = new Document(documentId, knowledgeBaseId, "doc.pdf",
                FileReference.of(documentId.asText()), DocumentLanguage.ENGLISH, DocumentMediaType.PDF, documentType);
        when(documents.findById(documentId)).thenReturn(Optional.of(document));
    }

    private ProcessDocument command() {
        return ProcessDocument.issue(jobId, knowledgeBaseId, documentId);
    }

    private static DocumentProcessingStrategy strategy(final DocumentType documentType) {
        final DocumentProcessingStrategy strategy = mock(DocumentProcessingStrategy.class);
        when(strategy.documentType()).thenReturn(documentType);
        return strategy;
    }
}
