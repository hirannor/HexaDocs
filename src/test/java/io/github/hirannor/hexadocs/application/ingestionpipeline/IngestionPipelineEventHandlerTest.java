package io.github.hirannor.hexadocs.application.ingestionpipeline;

import io.github.hirannor.hexadocs.application.document.service.DocumentTextExtracted;
import io.github.hirannor.hexadocs.application.document.service.DocumentTextExtractionFailed;
import io.github.hirannor.hexadocs.application.document.service.DocumentVectorIndexingFailed;
import io.github.hirannor.hexadocs.application.document.usecase.DocumentTextExtracting;
import io.github.hirannor.hexadocs.application.document.usecase.DocumentVectorIndexed;
import io.github.hirannor.hexadocs.application.document.usecase.DocumentVectorIndexing;
import io.github.hirannor.hexadocs.application.ingestionjob.usecase.IngestionJobCompleting;
import io.github.hirannor.hexadocs.application.ingestionjob.usecase.IngestionJobDisplaying;
import io.github.hirannor.hexadocs.application.ingestionjob.usecase.IngestionJobFailing;
import io.github.hirannor.hexadocs.application.ingestionjob.usecase.IngestionJobProgressRecording;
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
import org.mockito.InOrder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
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
    private IngestionJobProgressRecording progress;
    private DocumentVectorIndexing indexing;
    private DocumentTextExtracting extracting;
    private IngestionPipelineEventHandler handler;

    @BeforeEach
    void setUp() {
        starting = mock(IngestionJobStarting.class);
        completing = mock(IngestionJobCompleting.class);
        failing = mock(IngestionJobFailing.class);
        displaying = mock(IngestionJobDisplaying.class);
        progress = mock(IngestionJobProgressRecording.class);
        indexing = mock(DocumentVectorIndexing.class);
        extracting = mock(DocumentTextExtracting.class);
        handler = new IngestionPipelineEventHandler(starting, completing, failing, displaying, progress, indexing,
                extracting);
    }

    @Test
    void duplicateDocumentRegisteredIsAcknowledgedWithoutError() {
        when(starting.start(any())).thenThrow(new IngestionJobAlreadyExists(job(JobStatus.COMPLETED, false)));

        assertThatCode(() -> handler.handle(DocumentRegistered.record(documentId, knowledgeBaseId, "doc.pdf")))
                .doesNotThrowAnyException();
    }

    @ParameterizedTest
    @EnumSource(value = JobStatus.class, names = {"COMPLETED", "FAILED"})
    void everyEventForFinishedJobIsSkipped(final JobStatus status) {
        givenJob(status, false);

        handler.handle(IngestionJobStarted.record(jobId, documentId, knowledgeBaseId));
        handler.handle(DocumentTextExtracted.record(jobId, documentId, knowledgeBaseId));
        handler.handle(DocumentTextExtractionFailed.record(jobId, "boom"));
        handler.handle(DocumentVectorIndexed.record(jobId, documentId, knowledgeBaseId, 3));
        handler.handle(DocumentVectorIndexingFailed.record(jobId, "boom"));

        verifyNoInteractions(extracting, indexing, progress, completing, failing);
    }

    @Test
    void eventsForRunningJobAreProcessed() {
        givenJob(JobStatus.RUNNING, false);

        handler.handle(IngestionJobStarted.record(jobId, documentId, knowledgeBaseId));
        handler.handle(DocumentTextExtractionFailed.record(jobId, "boom"));
        handler.handle(DocumentVectorIndexed.record(jobId, documentId, knowledgeBaseId, 3));
        handler.handle(DocumentVectorIndexingFailed.record(jobId, "boom"));

        verify(extracting).extract(any());
        verify(completing).complete(jobId);
        verify(failing, times(2)).fail(any());
    }

    @Test
    void textExtractedRecordsProgressBeforeIndexing() {
        givenJob(JobStatus.RUNNING, false);

        handler.handle(DocumentTextExtracted.record(jobId, documentId, knowledgeBaseId));

        final InOrder order = inOrder(progress, indexing);
        order.verify(progress).markTextExtracted(jobId);
        order.verify(indexing).index(any());
    }

    @Test
    void duplicateExtractionIsNotRerunOnceTextIsExtracted() {
        givenJob(JobStatus.RUNNING, true);

        handler.handle(IngestionJobStarted.record(jobId, documentId, knowledgeBaseId));

        verifyNoInteractions(extracting);
    }

    @Test
    void duplicateExtractionFailureCannotFailJobOnceTextIsExtracted() {
        givenJob(JobStatus.RUNNING, true);

        handler.handle(DocumentTextExtractionFailed.record(jobId, "duplicate run failed"));

        verifyNoInteractions(failing);
    }

    @Test
    void indexingIsRetriedOnRedeliveredTextExtractedWhileRunning() {
        givenJob(JobStatus.RUNNING, true);

        handler.handle(DocumentTextExtracted.record(jobId, documentId, knowledgeBaseId));

        verify(indexing).index(any());
    }

    @Test
    void stageEventIsProcessedWhenJobIsNotVisibleYet() {
        when(displaying.displayBy(jobId)).thenReturn(Optional.empty());

        handler.handle(IngestionJobStarted.record(jobId, documentId, knowledgeBaseId));

        verify(extracting).extract(any());
    }

    private void givenJob(final JobStatus status, final boolean textExtracted) {
        when(displaying.displayBy(jobId)).thenReturn(Optional.of(job(status, textExtracted)));
    }

    private IngestionJob job(final JobStatus status, final boolean textExtracted) {
        return IngestionJob.empty()
                .id(jobId)
                .documentId(documentId)
                .kbId(knowledgeBaseId)
                .status(status)
                .textExtracted(textExtracted)
                .create();
    }
}
