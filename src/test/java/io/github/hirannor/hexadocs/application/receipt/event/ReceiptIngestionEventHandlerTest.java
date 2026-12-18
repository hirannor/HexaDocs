package io.github.hirannor.hexadocs.application.receipt.event;

import io.github.hirannor.hexadocs.application.document.service.processing.ReceiptProcessingRequested;
import io.github.hirannor.hexadocs.application.document.usecase.DocumentVectorIndexing;
import io.github.hirannor.hexadocs.application.document.usecase.IndexDocument;
import io.github.hirannor.hexadocs.application.ingestionjob.usecase.FailIngestionJob;
import io.github.hirannor.hexadocs.application.ingestionjob.usecase.IngestionJobCompleting;
import io.github.hirannor.hexadocs.application.ingestionjob.usecase.IngestionJobDisplaying;
import io.github.hirannor.hexadocs.application.ingestionjob.usecase.IngestionJobFailing;
import io.github.hirannor.hexadocs.application.receipt.service.ReceiptExtracted;
import io.github.hirannor.hexadocs.application.receipt.service.ReceiptExtractionFailed;
import io.github.hirannor.hexadocs.application.receipt.usecase.ExtractReceipt;
import io.github.hirannor.hexadocs.application.receipt.usecase.ReceiptExtracting;
import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJob;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobId;
import io.github.hirannor.hexadocs.domain.ingestionjob.JobStatus;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptDuplicateStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ReceiptIngestionEventHandlerTest {

    private final DocumentId documentId = DocumentId.generate();
    private final KnowledgeBaseId knowledgeBaseId = KnowledgeBaseId.generate();
    private final IngestionJobId jobId = IngestionJobId.generate();

    private IngestionJobDisplaying displaying;
    private IngestionJobCompleting completing;
    private IngestionJobFailing failing;
    private DocumentVectorIndexing indexing;
    private ReceiptExtracting extracting;

    @BeforeEach
    void setUp() {
        displaying = mock(IngestionJobDisplaying.class);
        completing = mock(IngestionJobCompleting.class);
        failing = mock(IngestionJobFailing.class);
        indexing = mock(DocumentVectorIndexing.class);
        extracting = mock(ReceiptExtracting.class);
        when(displaying.displayBy(jobId)).thenReturn(Optional.of(job(JobStatus.RUNNING, false)));
    }

    @Test
    void processingRequestStartsTheReceiptExtraction() {
        handler(true).handle(ReceiptProcessingRequested.record(jobId, documentId, knowledgeBaseId));

        final ArgumentCaptor<ExtractReceipt> command = ArgumentCaptor.forClass(ExtractReceipt.class);
        verify(extracting).extract(command.capture());
        assertThat(command.getValue().ingestionJobId()).isEqualTo(jobId);
        assertThat(command.getValue().documentId()).isEqualTo(documentId);
        assertThat(command.getValue().knowledgeBaseId()).isEqualTo(knowledgeBaseId);
    }

    @Test
    void processingRequestIsStillHandledOnceTheReceiptIsStoredSoARedriveContinues() {
        when(displaying.displayBy(jobId)).thenReturn(Optional.of(job(JobStatus.RUNNING, true)));

        handler(true).handle(ReceiptProcessingRequested.record(jobId, documentId, knowledgeBaseId));

        verify(extracting).extract(org.mockito.ArgumentMatchers.any());
    }

    @ParameterizedTest
    @EnumSource(value = ReceiptDuplicateStatus.class, names = {"UNIQUE", "SUSPECTED", "PENDING"})
    void extractedReceiptThatIsNotAConfirmedDuplicateIsIndexedWhenIndexingIsEnabled(
            final ReceiptDuplicateStatus status) {
        handler(true).handle(extracted(status));

        final ArgumentCaptor<IndexDocument> command = ArgumentCaptor.forClass(IndexDocument.class);
        verify(indexing).index(command.capture());
        assertThat(command.getValue().ingestionJobId()).isEqualTo(jobId);
        assertThat(command.getValue().documentId()).isEqualTo(documentId);
        assertThat(command.getValue().knowledgeBaseId()).isEqualTo(knowledgeBaseId);
        verifyNoInteractions(completing);
    }

    @Test
    void extractedEventWithoutADuplicateStatusIsIndexedAsBefore() {
        handler(true).handle(extracted(null));

        verify(indexing).index(org.mockito.ArgumentMatchers.any());
        verifyNoInteractions(completing);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void confirmedDuplicateCompletesTheJobWithoutIndexing(final boolean indexingEnabled) {
        handler(indexingEnabled).handle(extracted(ReceiptDuplicateStatus.CONFIRMED));

        verify(completing).complete(jobId);
        verifyNoInteractions(indexing);
    }

    @Test
    void extractedReceiptCompletesTheJobWithoutIndexingWhenIndexingIsDisabled() {
        handler(false).handle(extracted(ReceiptDuplicateStatus.UNIQUE));

        verify(completing).complete(jobId);
        verifyNoInteractions(indexing);
    }

    @Test
    void extractionFailureFailsTheJobWithItsError() {
        handler(true).handle(ReceiptExtractionFailed.record(jobId, "Receipt has neither line items nor a total"));

        final ArgumentCaptor<FailIngestionJob> command = ArgumentCaptor.forClass(FailIngestionJob.class);
        verify(failing).fail(command.capture());
        assertThat(command.getValue().ingestionJobId()).isEqualTo(jobId);
        assertThat(command.getValue().error()).isEqualTo("Receipt has neither line items nor a total");
    }

    @Test
    void extractionFailureIsIgnoredOnceTheReceiptIsStored() {
        when(displaying.displayBy(jobId)).thenReturn(Optional.of(job(JobStatus.RUNNING, true)));

        handler(true).handle(ReceiptExtractionFailed.record(jobId, "late duplicate"));

        verifyNoInteractions(failing);
    }

    @ParameterizedTest
    @EnumSource(value = JobStatus.class, names = {"COMPLETED", "FAILED"})
    void eventsForAFinishedJobAreSkipped(final JobStatus status) {
        when(displaying.displayBy(jobId)).thenReturn(Optional.of(job(status, false)));
        final ReceiptIngestionEventHandler handler = handler(false);

        handler.handle(ReceiptProcessingRequested.record(jobId, documentId, knowledgeBaseId));
        handler.handle(extracted(ReceiptDuplicateStatus.UNIQUE));
        handler.handle(ReceiptExtractionFailed.record(jobId, "error"));

        verifyNoInteractions(extracting, indexing, completing, failing);
    }

    private ReceiptIngestionEventHandler handler(final boolean indexingEnabled) {
        return new ReceiptIngestionEventHandler(displaying, completing, failing, indexing, extracting,
                new ReceiptProcessingProperties(indexingEnabled));
    }

    private ReceiptExtracted extracted(final ReceiptDuplicateStatus duplicateStatus) {
        return ReceiptExtracted.record(jobId, documentId, knowledgeBaseId, duplicateStatus);
    }

    private IngestionJob job(final JobStatus status, final boolean structuredDataStored) {
        return IngestionJob.empty().id(jobId).documentId(documentId).kbId(knowledgeBaseId).status(status)
                .textExtracted(true).documentClassified(true).structuredDataStored(structuredDataStored)
                .updatedAt(Instant.now()).create();
    }
}
