package io.github.hirannor.hexadocs.application.document.service.extraction;

import io.github.hirannor.hexadocs.application.document.port.extraction.ExtractedPage;
import io.github.hirannor.hexadocs.application.document.port.extraction.ExtractionMethod;
import io.github.hirannor.hexadocs.application.document.port.extraction.TextExtractor;
import io.github.hirannor.hexadocs.application.document.port.storage.document.DocumentStorage;
import io.github.hirannor.hexadocs.application.document.port.storage.documenttext.DocumentTextStorage;
import io.github.hirannor.hexadocs.application.document.usecase.ExtractDocumentText;
import io.github.hirannor.hexadocs.domain.document.Document;
import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.document.DocumentLanguage;
import io.github.hirannor.hexadocs.domain.document.DocumentMediaType;
import io.github.hirannor.hexadocs.domain.document.DocumentMetadataRepository;
import io.github.hirannor.hexadocs.domain.document.DocumentType;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJob;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobId;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobRepository;
import io.github.hirannor.hexadocs.domain.ingestionjob.JobStatus;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;
import io.github.hirannor.hexadocs.infrastructure.messaging.MessagePublisher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isA;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class DocumentTextExtractionServiceTest {

    private final DocumentId documentId = DocumentId.generate();
    private final KnowledgeBaseId knowledgeBaseId = KnowledgeBaseId.generate();
    private final IngestionJobId jobId = IngestionJobId.generate();
    private final List<ExtractedPage> pages = List.of(new ExtractedPage(1, "Hello", ExtractionMethod.TEXT_LAYER));

    private DocumentMetadataRepository documents;
    private DocumentStorage storage;
    private TextExtractor extractor;
    private MessagePublisher messages;
    private DocumentTextStorage documentTextStorage;
    private IngestionJobRepository ingestionJobs;
    private IngestionJob job;
    private PlatformTransactionManager transactionManager;
    private DocumentTextExtractionService service;

    @BeforeEach
    void setUp() {
        storage = mock(DocumentStorage.class);
        extractor = mock(TextExtractor.class);
        when(extractor.mediaTypes()).thenReturn(Set.of(DocumentMediaType.PDF));
        messages = mock(MessagePublisher.class);
        documentTextStorage = mock(DocumentTextStorage.class);
        ingestionJobs = mock(IngestionJobRepository.class);
        job = job(false);
        when(ingestionJobs.findByIdForUpdate(jobId)).thenAnswer(invocation -> Optional.of(job));
        transactionManager = mock(PlatformTransactionManager.class);
        when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());

        documents = mock(DocumentMetadataRepository.class);
        when(documents.findById(documentId)).thenReturn(Optional.of(new Document(documentId, knowledgeBaseId, "doc.pdf",
                null, DocumentLanguage.ENGLISH, DocumentMediaType.PDF, DocumentType.GENERAL)));
        when(storage.loadById(documentId, DocumentMediaType.PDF)).thenReturn(Optional.of(new byte[]{1, 2, 3}));

        service = new DocumentTextExtractionService(documents, storage, new TextExtractorSelection(List.of(extractor)),
                messages, documentTextStorage, ingestionJobs, transactionManager);
    }

    @Test
    void mediaTypeWithoutExtractorFailsTheStageBeforeLoadingTheFile() {
        final DocumentMediaType png = DocumentMediaType.of("image/png");
        when(documents.findById(documentId)).thenReturn(Optional.of(new Document(documentId, knowledgeBaseId,
                "scan.png", null, DocumentLanguage.ENGLISH, png, DocumentType.GENERAL)));

        service.extract(command());

        final ArgumentCaptor<DocumentTextExtractionFailed> failed =
                ArgumentCaptor.forClass(DocumentTextExtractionFailed.class);
        verify(messages).publish(failed.capture());
        assertEquals("No text extractor registered for media type: image/png", failed.getValue().error());
        verify(extractor, never()).extract(any());
        verifyNoInteractions(storage, transactionManager, documentTextStorage, ingestionJobs);
    }

    @Test
    void textsProgressAndSuccessEventAreWrittenInOneTransactionAfterExtraction() throws Exception {
        when(extractor.extract(any())).thenReturn(pages);

        service.extract(command());

        final InOrder order = inOrder(extractor, transactionManager, documentTextStorage, ingestionJobs, messages);
        order.verify(extractor).extract(any());
        order.verify(transactionManager).getTransaction(any());
        order.verify(documentTextStorage).save(documentId, pages);
        order.verify(ingestionJobs).findByIdForUpdate(jobId);
        order.verify(ingestionJobs).save(job);
        order.verify(messages).publish(isA(DocumentTextExtracted.class));
        order.verify(transactionManager).commit(any());
        verify(messages, never()).publish(isA(DocumentTextExtractionFailed.class));
    }

    @Test
    void failureInsideTheTransactionRollsBackBeforeTheFailureEventIsPublished() throws Exception {
        when(extractor.extract(any())).thenReturn(pages);
        when(ingestionJobs.findByIdForUpdate(jobId)).thenReturn(Optional.empty());

        service.extract(command());

        final InOrder order = inOrder(transactionManager, messages);
        order.verify(transactionManager).rollback(any());
        order.verify(messages).publish(isA(DocumentTextExtractionFailed.class));
        verify(transactionManager, never()).commit(any());
        verify(messages, never()).publish(isA(DocumentTextExtracted.class));
    }

    @Test
    void failingSuccessEventRollsBackTextsAndProgress() throws Exception {
        when(extractor.extract(any())).thenReturn(pages);
        doThrow(new IllegalStateException("outbox unavailable"))
                .when(messages).publish(isA(DocumentTextExtracted.class));

        service.extract(command());

        final InOrder order = inOrder(documentTextStorage, ingestionJobs, transactionManager, messages);
        order.verify(documentTextStorage).save(documentId, pages);
        order.verify(ingestionJobs).save(job);
        order.verify(transactionManager).rollback(any());
        order.verify(messages).publish(isA(DocumentTextExtractionFailed.class));
        verify(transactionManager, never()).commit(any());
    }

    @Test
    void extractionFailureOpensNoTransactionAndPublishesFailure() throws Exception {
        when(extractor.extract(any())).thenThrow(new IllegalStateException("OCR failed"));

        service.extract(command());

        verifyNoInteractions(transactionManager, documentTextStorage, ingestionJobs);
        verify(messages).publish(isA(DocumentTextExtractionFailed.class));
    }

    @Test
    void failureWithoutMessagePublishesTheExceptionClassName() throws Exception {
        when(extractor.extract(any())).thenThrow(new NullPointerException());

        service.extract(command());

        final ArgumentCaptor<DocumentTextExtractionFailed> failed =
                ArgumentCaptor.forClass(DocumentTextExtractionFailed.class);
        verify(messages).publish(failed.capture());
        assertEquals("java.lang.NullPointerException", failed.getValue().error());
    }

    @Test
    void failureWithMessagePublishesThatMessage() throws Exception {
        when(extractor.extract(any())).thenThrow(new IllegalStateException("OCR failed"));

        service.extract(command());

        final ArgumentCaptor<DocumentTextExtractionFailed> failed =
                ArgumentCaptor.forClass(DocumentTextExtractionFailed.class);
        verify(messages).publish(failed.capture());
        assertEquals("OCR failed", failed.getValue().error());
    }

    @Test
    void textExtractionProgressIsRecordedOnTheLockedJob() throws Exception {
        when(extractor.extract(any())).thenReturn(pages);

        service.extract(command());

        assertTrue(job.textExtracted());
        verify(ingestionJobs, never()).findById(any());
    }

    @Test
    void alreadyRecordedProgressIsNotSavedAgainButTheTextsAndEventAreStillWritten() throws Exception {
        when(extractor.extract(any())).thenReturn(pages);
        job = job(true);

        service.extract(command());

        verify(ingestionJobs, never()).save(any());
        verify(documentTextStorage).save(documentId, pages);
        verify(messages).publish(isA(DocumentTextExtracted.class));
        assertTrue(job.textExtracted());
        assertFalse(job.isFinished());
    }

    private IngestionJob job(final boolean textExtracted) {
        return IngestionJob.empty()
                .id(jobId)
                .documentId(documentId)
                .kbId(knowledgeBaseId)
                .status(JobStatus.RUNNING)
                .textExtracted(textExtracted)
                .updatedAt(Instant.parse("2026-01-01T00:00:00Z"))
                .create();
    }

    private ExtractDocumentText command() {
        return ExtractDocumentText.issue(jobId, documentId, knowledgeBaseId);
    }
}
