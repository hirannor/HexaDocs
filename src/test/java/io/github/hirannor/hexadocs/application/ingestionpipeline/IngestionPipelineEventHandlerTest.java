package io.github.hirannor.hexadocs.application.ingestionpipeline;

import io.github.hirannor.hexadocs.application.document.service.classification.DocumentClassificationFailed;
import io.github.hirannor.hexadocs.application.document.service.classification.DocumentClassified;
import io.github.hirannor.hexadocs.application.document.service.extraction.DocumentTextExtracted;
import io.github.hirannor.hexadocs.application.document.service.extraction.DocumentTextExtractionFailed;
import io.github.hirannor.hexadocs.application.document.service.indexing.DocumentVectorIndexingFailed;
import io.github.hirannor.hexadocs.application.document.service.processing.DocumentProcessingFailed;
import io.github.hirannor.hexadocs.application.document.usecase.ClassifyDocument;
import io.github.hirannor.hexadocs.application.document.usecase.DocumentClassifying;
import io.github.hirannor.hexadocs.application.document.usecase.DocumentProcessing;
import io.github.hirannor.hexadocs.application.document.usecase.DocumentTextExtracting;
import io.github.hirannor.hexadocs.application.document.usecase.DocumentVectorIndexed;
import io.github.hirannor.hexadocs.application.document.usecase.ProcessDocument;
import io.github.hirannor.hexadocs.application.ingestionjob.usecase.FailIngestionJob;
import io.github.hirannor.hexadocs.application.ingestionjob.usecase.IngestionJobCompleting;
import io.github.hirannor.hexadocs.application.ingestionjob.usecase.IngestionJobDisplaying;
import io.github.hirannor.hexadocs.application.ingestionjob.usecase.IngestionJobFailing;
import io.github.hirannor.hexadocs.application.ingestionjob.usecase.IngestionJobStarting;
import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.document.events.DocumentRegistered;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJob;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobAlreadyExists;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobId;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobStarted;
import io.github.hirannor.hexadocs.domain.ingestionjob.JobStatus;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class IngestionPipelineEventHandlerTest {

    private final DocumentId documentId = DocumentId.generate();
    private final KnowledgeBaseId knowledgeBaseId = KnowledgeBaseId.generate();
    private final IngestionJobId jobId = IngestionJobId.generate();

    private IngestionJobStarting starting;
    private IngestionJobCompleting completing;
    private IngestionJobFailing failing;
    private IngestionJobDisplaying displaying;
    private DocumentProcessing processing;
    private DocumentTextExtracting extracting;
    private DocumentClassifying classifying;
    private IngestionPipelineEventHandler handler;

    @BeforeEach
    void setUp() {
        starting = mock(IngestionJobStarting.class);
        completing = mock(IngestionJobCompleting.class);
        failing = mock(IngestionJobFailing.class);
        displaying = mock(IngestionJobDisplaying.class);
        processing = mock(DocumentProcessing.class);
        extracting = mock(DocumentTextExtracting.class);
        classifying = mock(DocumentClassifying.class);
        handler = new IngestionPipelineEventHandler(starting, completing, failing, displaying, processing, extracting,
                classifying);
    }

    @Test
    void duplicateDocumentRegisteredIsAcknowledgedWithoutError() {
        when(starting.start(any())).thenThrow(new IngestionJobAlreadyExists(job(JobStatus.COMPLETED, false, false)));

        assertThatCode(() -> handler.handle(DocumentRegistered.record(documentId, knowledgeBaseId, "doc.pdf")))
                .doesNotThrowAnyException();
    }

    @ParameterizedTest
    @EnumSource(value = JobStatus.class, names = {"COMPLETED", "FAILED"})
    void everyEventForFinishedJobIsSkipped(final JobStatus status) {
        givenJob(status, false, false);

        handler.handle(IngestionJobStarted.record(jobId, documentId, knowledgeBaseId));
        handler.handle(DocumentTextExtracted.record(jobId, documentId, knowledgeBaseId));
        handler.handle(DocumentTextExtractionFailed.record(jobId, "boom"));
        handler.handle(DocumentClassified.record(jobId, documentId, knowledgeBaseId));
        handler.handle(DocumentClassificationFailed.record(jobId, "boom"));
        handler.handle(DocumentProcessingFailed.record(jobId, "boom"));
        handler.handle(DocumentVectorIndexed.record(jobId, documentId, knowledgeBaseId, 3));
        handler.handle(DocumentVectorIndexingFailed.record(jobId, "boom"));

        verifyNoInteractions(extracting, classifying, processing, completing, failing);
    }

    @Test
    void eventsForRunningJobAreProcessed() {
        givenJob(JobStatus.RUNNING, false, false);

        handler.handle(IngestionJobStarted.record(jobId, documentId, knowledgeBaseId));
        handler.handle(DocumentTextExtractionFailed.record(jobId, "boom"));
        handler.handle(DocumentClassificationFailed.record(jobId, "boom"));
        handler.handle(DocumentProcessingFailed.record(jobId, "boom"));
        handler.handle(DocumentVectorIndexed.record(jobId, documentId, knowledgeBaseId, 3));
        handler.handle(DocumentVectorIndexingFailed.record(jobId, "boom"));

        verify(extracting).extract(any());
        verify(completing).complete(jobId);
        verify(failing, times(4)).fail(any());
    }

    @Test
    void textExtractedStartsClassification() {
        givenJob(JobStatus.RUNNING, true, false);

        handler.handle(DocumentTextExtracted.record(jobId, documentId, knowledgeBaseId));

        final ArgumentCaptor<ClassifyDocument> command = ArgumentCaptor.forClass(ClassifyDocument.class);
        verify(classifying).classify(command.capture());
        assertThat(command.getValue().ingestionJobId()).isEqualTo(jobId);
        assertThat(command.getValue().documentId()).isEqualTo(documentId);
        assertThat(command.getValue().knowledgeBaseId()).isEqualTo(knowledgeBaseId);
        verifyNoInteractions(processing);
    }

    @Test
    void documentClassifiedStartsProcessingByDocumentType() {
        givenJob(JobStatus.RUNNING, true, true);

        handler.handle(DocumentClassified.record(jobId, documentId, knowledgeBaseId));

        final ArgumentCaptor<ProcessDocument> command = ArgumentCaptor.forClass(ProcessDocument.class);
        verify(processing).process(command.capture());
        assertThat(command.getValue().ingestionJobId()).isEqualTo(jobId);
        assertThat(command.getValue().documentId()).isEqualTo(documentId);
        assertThat(command.getValue().knowledgeBaseId()).isEqualTo(knowledgeBaseId);
    }

    @Test
    void processingFailureFailsTheJobWithItsError() {
        givenJob(JobStatus.RUNNING, true, true);

        handler.handle(DocumentProcessingFailed.record(jobId, "Document not found"));

        final ArgumentCaptor<FailIngestionJob> command = ArgumentCaptor.forClass(FailIngestionJob.class);
        verify(failing).fail(command.capture());
        assertThat(command.getValue().ingestionJobId()).isEqualTo(jobId);
        assertThat(command.getValue().error()).isEqualTo("Document not found");
    }

    @Test
    void classificationFailureFailsTheJobWithItsError() {
        givenJob(JobStatus.RUNNING, true, false);

        handler.handle(DocumentClassificationFailed.record(jobId, "model unavailable"));

        final ArgumentCaptor<FailIngestionJob> command = ArgumentCaptor.forClass(FailIngestionJob.class);
        verify(failing).fail(command.capture());
        assertThat(command.getValue().ingestionJobId()).isEqualTo(jobId);
        assertThat(command.getValue().error()).isEqualTo("model unavailable");
    }

    @Test
    void duplicateExtractionIsNotRerunOnceTextIsExtracted() {
        givenJob(JobStatus.RUNNING, true, false);

        handler.handle(IngestionJobStarted.record(jobId, documentId, knowledgeBaseId));

        verifyNoInteractions(extracting);
    }

    @Test
    void duplicateExtractionFailureCannotFailJobOnceTextIsExtracted() {
        givenJob(JobStatus.RUNNING, true, false);

        handler.handle(DocumentTextExtractionFailed.record(jobId, "duplicate run failed"));

        verifyNoInteractions(failing);
    }

    @Test
    void duplicateClassificationIsNotRerunOnceDocumentIsClassified() {
        givenJob(JobStatus.RUNNING, true, true);

        handler.handle(DocumentTextExtracted.record(jobId, documentId, knowledgeBaseId));

        verifyNoInteractions(classifying);
    }

    @Test
    void duplicateClassificationFailureCannotFailJobOnceDocumentIsClassified() {
        givenJob(JobStatus.RUNNING, true, true);

        handler.handle(DocumentClassificationFailed.record(jobId, "duplicate run failed"));

        verifyNoInteractions(failing);
    }

    @Test
    void processingIsRetriedOnRedeliveredDocumentClassifiedWhileRunning() {
        givenJob(JobStatus.RUNNING, true, true);

        handler.handle(DocumentClassified.record(jobId, documentId, knowledgeBaseId));
        handler.handle(DocumentClassified.record(jobId, documentId, knowledgeBaseId));

        verify(processing, times(2)).process(any());
    }

    @Test
    void stageEventIsProcessedWhenJobIsNotVisibleYet() {
        when(displaying.displayBy(jobId)).thenReturn(Optional.empty());

        handler.handle(IngestionJobStarted.record(jobId, documentId, knowledgeBaseId));
        handler.handle(DocumentTextExtracted.record(jobId, documentId, knowledgeBaseId));

        verify(extracting).extract(any());
        verify(classifying).classify(any());
    }

    private void givenJob(final JobStatus status, final boolean textExtracted, final boolean documentClassified) {
        when(displaying.displayBy(jobId)).thenReturn(Optional.of(job(status, textExtracted, documentClassified)));
    }

    private IngestionJob job(final JobStatus status, final boolean textExtracted, final boolean documentClassified) {
        return IngestionJob.empty()
                .id(jobId)
                .documentId(documentId)
                .kbId(knowledgeBaseId)
                .status(status)
                .textExtracted(textExtracted)
                .documentClassified(documentClassified)
                .updatedAt(Instant.now())
                .create();
    }
}
