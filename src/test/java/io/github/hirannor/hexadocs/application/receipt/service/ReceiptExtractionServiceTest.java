package io.github.hirannor.hexadocs.application.receipt.service;

import io.github.hirannor.hexadocs.application.document.port.extraction.ExtractedPage;
import io.github.hirannor.hexadocs.application.document.port.extraction.ExtractionMethod;
import io.github.hirannor.hexadocs.application.document.port.storage.document.DocumentStorage;
import io.github.hirannor.hexadocs.application.document.port.storage.documenttext.DocumentTextStorage;
import io.github.hirannor.hexadocs.application.receipt.port.extraction.ExtractedReceipt;
import io.github.hirannor.hexadocs.application.receipt.port.extraction.ReceiptExtractor;
import io.github.hirannor.hexadocs.application.receipt.usecase.ExtractReceipt;
import io.github.hirannor.hexadocs.domain.document.Document;
import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.document.DocumentLanguage;
import io.github.hirannor.hexadocs.domain.document.DocumentMediaType;
import io.github.hirannor.hexadocs.domain.document.DocumentMetadataRepository;
import io.github.hirannor.hexadocs.domain.document.DocumentType;
import io.github.hirannor.hexadocs.domain.document.FileReference;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJob;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobId;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobRepository;
import io.github.hirannor.hexadocs.domain.ingestionjob.JobStatus;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBase;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseRepository;
import io.github.hirannor.hexadocs.domain.receipt.ContentFingerprint;
import io.github.hirannor.hexadocs.domain.receipt.CreateReceipt;
import io.github.hirannor.hexadocs.domain.receipt.Receipt;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptDuplicateStatus;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptId;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptLineItem;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptRepository;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptValidationCode;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptValidationFinding;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptValidationStatus;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptValidator;
import io.github.hirannor.hexadocs.infrastructure.messaging.MessagePublisher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Currency;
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

class ReceiptExtractionServiceTest {

    private static final Instant UPDATED_AT = Instant.parse("2026-01-01T00:00:00Z");

    /**
     * SHA-256 of the stored file content {@code "abc"} (FIPS 180-2 test vector).
     */
    private static final ContentFingerprint FILE_FINGERPRINT =
            ContentFingerprint.from("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");

    private final DocumentId documentId = DocumentId.generate();
    private final KnowledgeBaseId knowledgeBaseId = KnowledgeBaseId.generate();
    private final IngestionJobId jobId = IngestionJobId.generate();

    private DocumentMetadataRepository documents;
    private DocumentStorage documentStorage;
    private DocumentTextStorage documentTexts;
    private ReceiptExtractor extractor;
    private ReceiptRepository receipts;
    private IngestionJobRepository ingestionJobs;
    private KnowledgeBaseRepository knowledgeBases;
    private MessagePublisher messages;
    private PlatformTransactionManager transactionManager;
    private IngestionJob locked;
    private ReceiptExtractionService service;

    @BeforeEach
    void setUp() {
        documents = mock(DocumentMetadataRepository.class);
        documentStorage = mock(DocumentStorage.class);
        documentTexts = mock(DocumentTextStorage.class);
        extractor = mock(ReceiptExtractor.class);
        receipts = mock(ReceiptRepository.class);
        ingestionJobs = mock(IngestionJobRepository.class);
        messages = mock(MessagePublisher.class);
        transactionManager = mock(PlatformTransactionManager.class);
        when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());

        when(documentTexts.load(documentId)).thenReturn(List.of(
                new ExtractedPage(1, "SHOP LTD", ExtractionMethod.OCR),
                new ExtractedPage(2, "MILK 2.50\nTOTAL 2.50", ExtractionMethod.OCR)));

        when(documents.findById(documentId)).thenReturn(Optional.of(Document.empty().id(documentId)
                .kbId(knowledgeBaseId).name("receipt.png").fileReference(FileReference.of(documentId.asText()))
                .language(DocumentLanguage.ENGLISH).mediaType(DocumentMediaType.PNG)
                .documentType(DocumentType.RECEIPT).createDocument()));
        when(documentStorage.loadById(documentId, DocumentMediaType.PNG))
                .thenReturn(Optional.of("abc".getBytes(StandardCharsets.US_ASCII)));

        when(ingestionJobs.findById(jobId)).thenReturn(Optional.of(job(JobStatus.RUNNING, false)));
        locked = job(JobStatus.RUNNING, false);
        when(ingestionJobs.findByIdForUpdate(jobId)).thenAnswer(invocation -> Optional.of(locked));

        knowledgeBases = mock(KnowledgeBaseRepository.class);
        when(knowledgeBases.findByIdForUpdate(knowledgeBaseId))
                .thenReturn(Optional.of(new KnowledgeBase(knowledgeBaseId, "Receipts")));

        service = new ReceiptExtractionService(documents, documentStorage, documentTexts, extractor, receipts,
                ingestionJobs, knowledgeBases, messages,
                new ReceiptValidator(new BigDecimal("0.01"),
                        Clock.fixed(Instant.parse("2026-12-17T12:00:00Z"), ZoneOffset.UTC)),
                transactionManager);
    }

    @Test
    void consistentReceiptIsStoredValidated() {
        when(extractor.extract(anyString())).thenReturn(extracted());

        service.extract(command());

        final ArgumentCaptor<Receipt> receipt = ArgumentCaptor.forClass(Receipt.class);
        verify(receipts).save(receipt.capture());
        assertThat(receipt.getValue().validationStatus()).isEqualTo(ReceiptValidationStatus.VALID);
        assertThat(receipt.getValue().validationFindings()).isEmpty();
    }

    @Test
    void receiptWithoutEarlierMatchIsStoredUniqueWithTheFingerprintOfItsFile() {
        when(extractor.extract(anyString())).thenReturn(extracted());

        service.extract(command());

        verify(receipts).findDuplicateCandidates(knowledgeBaseId, FILE_FINGERPRINT, LocalDate.of(2026, 12, 17));
        final ArgumentCaptor<Receipt> receipt = ArgumentCaptor.forClass(Receipt.class);
        verify(receipts).save(receipt.capture());
        assertThat(receipt.getValue().contentFingerprint()).isEqualTo(FILE_FINGERPRINT);
        assertThat(receipt.getValue().duplicateStatus()).isEqualTo(ReceiptDuplicateStatus.UNIQUE);
        assertThat(receipt.getValue().duplicateOf()).isNull();
        assertThat(publishedExtracted().duplicateStatus()).isEqualTo(ReceiptDuplicateStatus.UNIQUE);
    }

    @Test
    void identicalFileIsStoredAsConfirmedDuplicateAndTheJobContinues() {
        final Receipt original = storedReceipt(FILE_FINGERPRINT, "OTHER SHOP", "99.00");
        when(receipts.findDuplicateCandidates(knowledgeBaseId, FILE_FINGERPRINT, LocalDate.of(2026, 12, 17)))
                .thenReturn(List.of(original));
        when(extractor.extract(anyString())).thenReturn(extracted());

        service.extract(command());

        final ArgumentCaptor<Receipt> receipt = ArgumentCaptor.forClass(Receipt.class);
        verify(receipts).save(receipt.capture());
        assertThat(receipt.getValue().duplicateStatus()).isEqualTo(ReceiptDuplicateStatus.CONFIRMED);
        assertThat(receipt.getValue().duplicateOf()).isEqualTo(original.id());
        assertThat(publishedExtracted().duplicateStatus()).isEqualTo(ReceiptDuplicateStatus.CONFIRMED);
        verify(messages, never()).publish(isA(ReceiptExtractionFailed.class));
        assertThat(locked.structuredDataStored()).isTrue();
    }

    @Test
    void differentFileWithMatchingDataIsStoredAsSuspectedDuplicate() {
        final Receipt original = storedReceipt(ContentFingerprint.of(new byte[]{9}), "Shop Ltd.", "2.50");
        when(receipts.findDuplicateCandidates(knowledgeBaseId, FILE_FINGERPRINT, LocalDate.of(2026, 12, 17)))
                .thenReturn(List.of(original));
        when(extractor.extract(anyString())).thenReturn(extracted());

        service.extract(command());

        final ArgumentCaptor<Receipt> receipt = ArgumentCaptor.forClass(Receipt.class);
        verify(receipts).save(receipt.capture());
        assertThat(receipt.getValue().duplicateStatus()).isEqualTo(ReceiptDuplicateStatus.SUSPECTED);
        assertThat(receipt.getValue().duplicateOf()).isEqualTo(original.id());
        assertThat(publishedExtracted().duplicateStatus()).isEqualTo(ReceiptDuplicateStatus.SUSPECTED);
    }

    @Test
    void duplicateCandidatesAreLoadedAfterTheJobAndThenTheKnowledgeBaseAreLockedInTheResultTransaction() {
        when(extractor.extract(anyString())).thenReturn(extracted());

        service.extract(command());

        final InOrder order = inOrder(documentStorage, extractor, transactionManager, ingestionJobs, knowledgeBases,
                receipts);
        order.verify(documentStorage).loadById(documentId, DocumentMediaType.PNG);
        order.verify(extractor).extract(anyString());
        order.verify(transactionManager).getTransaction(any());
        order.verify(ingestionJobs).findByIdForUpdate(jobId);
        order.verify(knowledgeBases).findByIdForUpdate(knowledgeBaseId);
        order.verify(receipts).findDuplicateCandidates(any(), any(), any());
        order.verify(receipts).save(any(Receipt.class));
        order.verify(transactionManager).commit(any());
    }

    @Test
    void missingKnowledgeBaseFailsTheStageWithoutStoringTheReceipt() {
        when(extractor.extract(anyString())).thenReturn(extracted());
        when(knowledgeBases.findByIdForUpdate(knowledgeBaseId)).thenReturn(Optional.empty());

        service.extract(command());

        assertFailed("Knowledge base not found: " + knowledgeBaseId.asText());
        verify(transactionManager).rollback(any());
        verify(receipts, never()).findDuplicateCandidates(any(), any(), any());
        verify(receipts, never()).save(any());
        verify(messages, never()).publish(isA(ReceiptExtracted.class));
    }

    @Test
    void missingStoredFileFailsTheStageWithoutCallingTheExtractor() {
        when(documentStorage.loadById(documentId, DocumentMediaType.PNG)).thenReturn(Optional.empty());

        service.extract(command());

        assertFailed("Stored file not found for documentId: " + documentId.asText());
        verifyNoInteractions(extractor, transactionManager);
    }

    @Test
    void receiptThatNeedsReviewIsStoredWithItsFindingsAndTheJobContinues() {
        // The printed total 3.00 does not match the line total 2.50
        when(extractor.extract(anyString())).thenReturn(new ExtractedReceipt("SHOP LTD", LocalDate.of(2026, 12, 17),
                null, Currency.getInstance("EUR"),
                List.of(ReceiptLineItem.of("MILK", null, null, null, new BigDecimal("2.50"))), List.of(), List.of(),
                new BigDecimal("3.00")));

        service.extract(command());

        final InOrder order = inOrder(transactionManager, ingestionJobs, receipts, messages);
        order.verify(transactionManager).getTransaction(any());
        order.verify(ingestionJobs).save(locked);
        order.verify(receipts).save(any(Receipt.class));
        order.verify(messages).publish(isA(ReceiptExtracted.class));
        order.verify(transactionManager).commit(any());
        verify(messages, never()).publish(isA(ReceiptExtractionFailed.class));
        verify(transactionManager, never()).rollback(any());
        assertThat(locked.structuredDataStored()).isTrue();

        final ArgumentCaptor<Receipt> receipt = ArgumentCaptor.forClass(Receipt.class);
        verify(receipts).save(receipt.capture());
        assertThat(receipt.getValue().validationStatus()).isEqualTo(ReceiptValidationStatus.NEEDS_REVIEW);
        assertThat(receipt.getValue().validationFindings()).extracting(ReceiptValidationFinding::code)
                .containsExactly(ReceiptValidationCode.TOTAL_MISMATCH);
        assertThat(receipt.getValue().total()).isEqualTo(new BigDecimal("3.00"));
    }

    @Test
    void extractorGetsThePageTextsJoinedInOrder() {
        when(extractor.extract(anyString())).thenReturn(extracted());

        service.extract(command());

        verify(extractor).extract("SHOP LTD\n\nMILK 2.50\nTOTAL 2.50");
    }

    @Test
    void receiptProgressAndSuccessEventAreWrittenInOneTransactionAfterTheExtractorCall() {
        when(extractor.extract(anyString())).thenReturn(extracted());

        service.extract(command());

        final InOrder order = inOrder(extractor, transactionManager, ingestionJobs, receipts, messages);
        order.verify(extractor).extract(anyString());
        order.verify(transactionManager).getTransaction(any());
        order.verify(ingestionJobs).findByIdForUpdate(jobId);
        order.verify(ingestionJobs).save(locked);
        order.verify(receipts).save(any(Receipt.class));
        order.verify(messages).publish(isA(ReceiptExtracted.class));
        order.verify(transactionManager).commit(any());
        verify(messages, never()).publish(isA(ReceiptExtractionFailed.class));

        assertThat(locked.structuredDataStored()).isTrue();

        final ArgumentCaptor<Receipt> receipt = ArgumentCaptor.forClass(Receipt.class);
        verify(receipts).save(receipt.capture());
        assertThat(receipt.getValue().documentId()).isEqualTo(documentId);
        assertThat(receipt.getValue().knowledgeBaseId()).isEqualTo(knowledgeBaseId);
        assertThat(receipt.getValue().merchantName()).isEqualTo("SHOP LTD");
        assertThat(receipt.getValue().purchaseDate()).isEqualTo(LocalDate.of(2026, 12, 17));
        assertThat(receipt.getValue().currency()).isEqualTo(Currency.getInstance("EUR"));
        assertThat(receipt.getValue().total()).isEqualTo(new BigDecimal("2.50"));

        final ArgumentCaptor<ReceiptExtracted> event = ArgumentCaptor.forClass(ReceiptExtracted.class);
        verify(messages).publish(event.capture());
        assertThat(event.getValue().ingestionJobId()).isEqualTo(jobId);
        assertThat(event.getValue().documentId()).isEqualTo(documentId);
        assertThat(event.getValue().knowledgeBaseId()).isEqualTo(knowledgeBaseId);
    }

    @Test
    void resultStoredConcurrentlyIsDiscardedWithoutChangesOrEvents() {
        when(extractor.extract(anyString())).thenReturn(extracted());
        locked = job(JobStatus.RUNNING, true);

        service.extract(command());

        verifyNoInteractions(knowledgeBases);
        verify(receipts, never()).findDuplicateCandidates(any(), any(), any());
        verify(receipts, never()).save(any());
        verify(ingestionJobs, never()).save(any());
        verifyNoInteractions(messages);
    }

    @Test
    void resultForAJobFinishedDuringExtractionIsDiscardedWithoutChangesOrEvents() {
        when(extractor.extract(anyString())).thenReturn(extracted());
        locked = job(JobStatus.FAILED, false);

        service.extract(command());

        verifyNoInteractions(knowledgeBases);
        verify(receipts, never()).save(any());
        verify(ingestionJobs, never()).save(any());
        verifyNoInteractions(messages);
    }

    @ParameterizedTest
    @EnumSource(value = ReceiptDuplicateStatus.class, names = {"UNIQUE", "SUSPECTED", "CONFIRMED"})
    void storedReceiptContinuesThePipelineWithItsDuplicateStatusWithoutExtractingAgain(
            final ReceiptDuplicateStatus status) {
        when(ingestionJobs.findById(jobId)).thenReturn(Optional.of(job(JobStatus.RUNNING, true)));
        final Receipt stored = Receipt.empty().id(ReceiptId.generate()).documentId(documentId)
                .knowledgeBaseId(knowledgeBaseId).contentFingerprint(FILE_FINGERPRINT).merchantName("SHOP LTD")
                .total(new BigDecimal("2.50")).duplicateStatus(status)
                .duplicateOf(status == ReceiptDuplicateStatus.UNIQUE ? null : ReceiptId.generate()).create();
        when(receipts.findByDocumentId(documentId)).thenReturn(Optional.of(stored));

        service.extract(command());

        verifyNoInteractions(extractor, documentTexts, documentStorage, transactionManager);
        verify(receipts, never()).save(any());
        verify(ingestionJobs, never()).findByIdForUpdate(any());
        final ReceiptExtracted event = publishedExtracted();
        assertThat(event.ingestionJobId()).isEqualTo(jobId);
        assertThat(event.documentId()).isEqualTo(documentId);
        assertThat(event.duplicateStatus()).isEqualTo(status);
    }

    @Test
    void storedReceiptThatCannotBeFoundFailsTheStage() {
        when(ingestionJobs.findById(jobId)).thenReturn(Optional.of(job(JobStatus.RUNNING, true)));
        when(receipts.findByDocumentId(documentId)).thenReturn(Optional.empty());

        service.extract(command());

        assertFailed("Stored receipt not found for documentId: " + documentId.asText());
        verifyNoInteractions(extractor);
    }

    @ParameterizedTest
    @EnumSource(value = JobStatus.class, names = {"COMPLETED", "FAILED"})
    void finishedJobIsSkippedWithoutExtractionOrEvents(final JobStatus status) {
        when(ingestionJobs.findById(jobId)).thenReturn(Optional.of(job(status, true)));

        service.extract(command());

        verifyNoInteractions(extractor, documentTexts, documentStorage, receipts, transactionManager, messages);
    }

    @Test
    void unknownJobFailsTheStage() {
        when(ingestionJobs.findById(jobId)).thenReturn(Optional.empty());

        service.extract(command());

        assertFailed("Job not found: " + jobId);
        verifyNoInteractions(extractor, transactionManager);
    }

    @Test
    void extractorFailurePublishesTheFailureWithItsMessage() {
        when(extractor.extract(anyString()))
                .thenThrow(new IllegalStateException("Receipt extraction returned an invalid purchase date: x"));

        service.extract(command());

        assertFailed("Receipt extraction returned an invalid purchase date: x");
        verifyNoInteractions(transactionManager);
        verify(receipts, never()).save(any());
    }

    @Test
    void receiptWithoutLineItemsOrTotalFailsTheStage() {
        when(extractor.extract(anyString())).thenReturn(new ExtractedReceipt("SHOP LTD", null, null, null, List.of(),
                List.of(), List.of(), null));

        service.extract(command());

        assertFailed("Receipt has neither line items nor a total");
        verifyNoInteractions(transactionManager);
    }

    @Test
    void missingExtractedTextFailsTheStageWithoutCallingTheExtractor() {
        when(documentTexts.load(documentId)).thenReturn(List.of());

        service.extract(command());

        assertFailed("Extracted text not found for documentId: " + documentId);
        verifyNoInteractions(extractor);
    }

    @Test
    void failureInsideTheTransactionRollsBackBeforeTheFailureEventIsPublished() {
        when(extractor.extract(anyString())).thenReturn(extracted());
        doThrow(new IllegalStateException("duplicate key")).when(receipts).save(any());

        service.extract(command());

        final InOrder order = inOrder(transactionManager, messages);
        order.verify(transactionManager).rollback(any());
        order.verify(messages).publish(isA(ReceiptExtractionFailed.class));
        verify(messages, never()).publish(isA(ReceiptExtracted.class));
    }

    private void assertFailed(final String error) {
        final ArgumentCaptor<ReceiptExtractionFailed> failed = ArgumentCaptor.forClass(ReceiptExtractionFailed.class);
        verify(messages).publish(failed.capture());
        assertThat(failed.getValue().ingestionJobId()).isEqualTo(jobId);
        assertThat(failed.getValue().error()).isEqualTo(error);
    }

    private ReceiptExtracted publishedExtracted() {
        final ArgumentCaptor<ReceiptExtracted> event = ArgumentCaptor.forClass(ReceiptExtracted.class);
        verify(messages).publish(event.capture());
        return event.getValue();
    }

    private ExtractReceipt command() {
        return ExtractReceipt.issue(jobId, documentId, knowledgeBaseId);
    }

    private IngestionJob job(final JobStatus status, final boolean structuredDataStored) {
        return IngestionJob.empty()
                .id(jobId)
                .documentId(documentId)
                .kbId(knowledgeBaseId)
                .status(status)
                .textExtracted(true)
                .documentClassified(true)
                .structuredDataStored(structuredDataStored)
                .updatedAt(UPDATED_AT)
                .create();
    }

    /**
     * A receipt stored earlier in the same knowledge base, from another document, on the same day in EUR.
     */
    private Receipt storedReceipt(final ContentFingerprint fingerprint, final String merchant, final String total) {
        return Receipt.create(CreateReceipt.issue(DocumentId.generate(), knowledgeBaseId, fingerprint, merchant,
                LocalDate.of(2026, 12, 17), null, Currency.getInstance("EUR"), List.of(), List.of(), List.of(),
                new BigDecimal(total)));
    }

    private static ExtractedReceipt extracted() {
        return new ExtractedReceipt("SHOP LTD", LocalDate.of(2026, 12, 17), null, Currency.getInstance("EUR"),
                List.of(ReceiptLineItem.of("MILK", null, null, null, new BigDecimal("2.50"))), List.of(), List.of(),
                new BigDecimal("2.50"));
    }
}
