package io.github.hirannor.hexadocs.application.document.service;

import io.github.hirannor.hexadocs.application.document.port.classification.DocumentClassifier;
import io.github.hirannor.hexadocs.application.document.port.extraction.ExtractedPage;
import io.github.hirannor.hexadocs.application.document.port.extraction.ExtractionMethod;
import io.github.hirannor.hexadocs.application.document.port.storage.documenttext.DocumentTextStorage;
import io.github.hirannor.hexadocs.application.document.usecase.ClassifyDocument;
import io.github.hirannor.hexadocs.application.ingestionjob.usecase.IngestionJobProgressRecording;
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
import org.mockito.InOrder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isA;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class DocumentClassificationServiceTest {

    private final DocumentId documentId = DocumentId.generate();
    private final KnowledgeBaseId knowledgeBaseId = KnowledgeBaseId.generate();
    private final IngestionJobId jobId = IngestionJobId.generate();

    private DocumentMetadataRepository documents;
    private DocumentTextStorage documentTextStorage;
    private DocumentClassifier classifier;
    private IngestionJobProgressRecording progress;
    private MessagePublisher messages;
    private PlatformTransactionManager transactionManager;
    private Document document;
    private DocumentClassificationService service;

    @BeforeEach
    void setUp() {
        documents = mock(DocumentMetadataRepository.class);
        documentTextStorage = mock(DocumentTextStorage.class);
        classifier = mock(DocumentClassifier.class);
        progress = mock(IngestionJobProgressRecording.class);
        messages = mock(MessagePublisher.class);
        transactionManager = mock(PlatformTransactionManager.class);
        when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());

        document = new Document(documentId, knowledgeBaseId, "receipt.png", FileReference.of(documentId.asText()),
                DocumentLanguage.ENGLISH, DocumentMediaType.of("image/png"), DocumentType.GENERAL);
        when(documents.findById(documentId)).thenReturn(Optional.of(document));
        when(documentTextStorage.load(documentId)).thenReturn(List.of(
                new ExtractedPage(1, "SHOP LTD", ExtractionMethod.OCR),
                new ExtractedPage(2, "  ", ExtractionMethod.OCR),
                new ExtractedPage(3, "TOTAL 12.50", ExtractionMethod.OCR)));

        service = new DocumentClassificationService(documents, documentTextStorage, classifier, progress, messages,
                transactionManager);
    }

    @Test
    void classifierGetsTheNonBlankPageTextsInOrder() {
        when(classifier.classify(anyString())).thenReturn(DocumentType.RECEIPT);
        when(progress.markDocumentClassified(jobId)).thenReturn(true);

        service.classify(command());

        verify(classifier).classify("SHOP LTD\n\nTOTAL 12.50");
    }

    @Test
    void typeProgressAndSuccessEventAreWrittenInOneTransactionAfterTheClassifierCall() {
        when(classifier.classify(anyString())).thenReturn(DocumentType.RECEIPT);
        when(progress.markDocumentClassified(jobId)).thenReturn(true);

        service.classify(command());

        final InOrder order = inOrder(classifier, transactionManager, progress, documents, messages);
        order.verify(classifier).classify(anyString());
        order.verify(transactionManager).getTransaction(any());
        order.verify(progress).markDocumentClassified(jobId);
        order.verify(documents).save(document);
        order.verify(messages).publish(isA(DocumentClassified.class));
        order.verify(transactionManager).commit(any());
        verify(messages, never()).publish(isA(DocumentClassificationFailed.class));

        assertThat(document.documentType()).isEqualTo(DocumentType.RECEIPT);
        final ArgumentCaptor<DocumentClassified> classified = ArgumentCaptor.forClass(DocumentClassified.class);
        verify(messages).publish(classified.capture());
        assertThat(classified.getValue().ingestionJobId()).isEqualTo(jobId);
        assertThat(classified.getValue().documentId()).isEqualTo(documentId);
        assertThat(classified.getValue().knowledgeBaseId()).isEqualTo(knowledgeBaseId);
    }

    @Test
    void generalClassificationIsRecordedLikeAnyOtherType() {
        when(classifier.classify(anyString())).thenReturn(DocumentType.GENERAL);
        when(progress.markDocumentClassified(jobId)).thenReturn(true);

        service.classify(command());

        assertThat(document.documentType()).isEqualTo(DocumentType.GENERAL);
        verify(documents).save(document);
        verify(messages).publish(isA(DocumentClassified.class));
    }

    @Test
    void lateOrDuplicateResultIsDiscardedWithoutChangingTheDocumentOrPublishing() {
        when(classifier.classify(anyString())).thenReturn(DocumentType.RECEIPT);
        when(progress.markDocumentClassified(jobId)).thenReturn(false);

        service.classify(command());

        assertThat(document.documentType()).isEqualTo(DocumentType.GENERAL);
        verify(documents, never()).save(any());
        verifyNoInteractions(messages);
        verify(transactionManager).commit(any());
    }

    @Test
    void classifierInfrastructureFailureFailsTheStageWithoutATransaction() {
        when(classifier.classify(anyString())).thenThrow(new IllegalStateException("Connection refused"));

        service.classify(command());

        verifyNoInteractions(transactionManager, progress);
        verify(documents, never()).save(any());
        final ArgumentCaptor<DocumentClassificationFailed> failed =
                ArgumentCaptor.forClass(DocumentClassificationFailed.class);
        verify(messages).publish(failed.capture());
        assertThat(failed.getValue().ingestionJobId()).isEqualTo(jobId);
        assertThat(failed.getValue().error()).isEqualTo("Connection refused");
    }

    @Test
    void failureInsideTheTransactionRollsBackBeforeTheFailureEventIsPublished() {
        when(classifier.classify(anyString())).thenReturn(DocumentType.RECEIPT);
        when(progress.markDocumentClassified(jobId)).thenReturn(true);
        doThrow(new IllegalStateException("outbox unavailable"))
                .when(messages).publish(isA(DocumentClassified.class));

        service.classify(command());

        final InOrder order = inOrder(documents, transactionManager, messages);
        order.verify(documents).save(document);
        order.verify(transactionManager).rollback(any());
        order.verify(messages).publish(isA(DocumentClassificationFailed.class));
        verify(transactionManager, never()).commit(any());
    }

    @Test
    void missingExtractedTextFailsTheStageWithoutCallingTheClassifier() {
        when(documentTextStorage.load(documentId)).thenReturn(List.of(new ExtractedPage(1, " ", ExtractionMethod.OCR)));

        service.classify(command());

        verifyNoInteractions(classifier, transactionManager);
        final ArgumentCaptor<DocumentClassificationFailed> failed =
                ArgumentCaptor.forClass(DocumentClassificationFailed.class);
        verify(messages).publish(failed.capture());
        assertThat(failed.getValue().error()).isEqualTo("Extracted text not found for documentId: " + documentId);
    }

    @Test
    void missingDocumentFailsTheStage() {
        when(documents.findById(documentId)).thenReturn(Optional.empty());

        service.classify(command());

        verifyNoInteractions(classifier, transactionManager);
        verify(messages).publish(isA(DocumentClassificationFailed.class));
    }

    private ClassifyDocument command() {
        return ClassifyDocument.issue(jobId, documentId, knowledgeBaseId);
    }
}
