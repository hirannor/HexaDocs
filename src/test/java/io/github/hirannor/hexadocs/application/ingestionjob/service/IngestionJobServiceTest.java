package io.github.hirannor.hexadocs.application.ingestionjob.service;

import io.github.hirannor.hexadocs.application.ingestionjob.usecase.FailIngestionJob;
import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJob;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobAlreadyExists;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobId;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobRepository;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobStarted;
import io.github.hirannor.hexadocs.domain.ingestionjob.JobStatus;
import io.github.hirannor.hexadocs.domain.ingestionjob.StartIngestionJob;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;
import io.github.hirannor.hexadocs.infrastructure.messaging.MessagePublisher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class IngestionJobServiceTest {

    private static final Instant UPDATED_AT = Instant.parse("2026-12-16T12:00:00Z");

    private final DocumentId documentId = DocumentId.generate();
    private final KnowledgeBaseId knowledgeBaseId = KnowledgeBaseId.generate();

    private IngestionJobRepository ingestionJobs;
    private MessagePublisher messages;
    private IngestionJobService service;

    @BeforeEach
    void setUp() {
        ingestionJobs = mock(IngestionJobRepository.class);
        messages = mock(MessagePublisher.class);
        service = new IngestionJobService(ingestionJobs, messages);
    }

    @Test
    void startCreatesRunningJobAndPublishesStartedEvent() {
        when(ingestionJobs.findByDocumentId(documentId)).thenReturn(Optional.empty());

        final IngestionJobId jobId = service.start(StartIngestionJob.issue(documentId, knowledgeBaseId));

        final ArgumentCaptor<IngestionJob> saved = ArgumentCaptor.forClass(IngestionJob.class);
        verify(ingestionJobs).save(saved.capture());
        assertThat(saved.getValue().id()).isEqualTo(jobId);
        assertThat(saved.getValue().status()).isEqualTo(JobStatus.RUNNING);
        verify(messages).publish(any(IngestionJobStarted.class));
    }

    @Test
    void startRejectsSecondJobForSameDocumentWithoutSavingOrPublishing() {
        final IngestionJob existing = job(JobStatus.COMPLETED, null);
        when(ingestionJobs.findByDocumentId(documentId)).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> service.start(StartIngestionJob.issue(documentId, knowledgeBaseId)))
                .isInstanceOfSatisfying(IngestionJobAlreadyExists.class, e -> {
                    assertThat(e.ingestionJobId()).isEqualTo(existing.id());
                    assertThat(e.status()).isEqualTo(JobStatus.COMPLETED);
                });

        verify(ingestionJobs, never()).save(any());
        verify(messages, never()).publish(any());
    }

    @Test
    void failOnCompletedJobLeavesItCompleted() {
        final IngestionJob completed = job(JobStatus.COMPLETED, null);
        when(ingestionJobs.findByIdForUpdate(completed.id())).thenReturn(Optional.of(completed));

        service.fail(FailIngestionJob.issue(completed.id(), "duplicate run failed"));

        assertThat(completed.status()).isEqualTo(JobStatus.COMPLETED);
        assertThat(completed.error()).isNull();
        verify(messages, never()).publish(any());
    }

    @Test
    void completeOnFailedJobLeavesItFailed() {
        final IngestionJob failed = job(JobStatus.FAILED, "original error");
        when(ingestionJobs.findByIdForUpdate(failed.id())).thenReturn(Optional.of(failed));

        service.complete(failed.id());

        assertThat(failed.status()).isEqualTo(JobStatus.FAILED);
        assertThat(failed.error()).isEqualTo("original error");
        verify(messages, never()).publish(any());
    }

    @Test
    void markTextExtractedSavesOnlyOnFirstCall() {
        final IngestionJob running = job(JobStatus.RUNNING, null);
        when(ingestionJobs.findByIdForUpdate(running.id())).thenReturn(Optional.of(running));

        service.markTextExtracted(running.id());
        service.markTextExtracted(running.id());

        assertThat(running.textExtracted()).isTrue();
        verify(ingestionJobs).save(running);
    }

    @Test
    void markDocumentClassifiedRecordsAndSavesOnlyOnFirstCall() {
        final IngestionJob extracted = job(JobStatus.RUNNING, null, true, false);
        when(ingestionJobs.findByIdForUpdate(extracted.id())).thenReturn(Optional.of(extracted));

        assertThat(service.markDocumentClassified(extracted.id())).isTrue();
        assertThat(service.markDocumentClassified(extracted.id())).isFalse();

        assertThat(extracted.documentClassified()).isTrue();
        verify(ingestionJobs, times(2)).findByIdForUpdate(extracted.id());
        verify(ingestionJobs).save(extracted);
    }

    @Test
    void markDocumentClassifiedRejectsResultForAlreadyClassifiedJob() {
        // A concurrent run committed its classification first; this run's result must not be applied.
        final IngestionJob classified = job(JobStatus.RUNNING, null, true, true);
        when(ingestionJobs.findByIdForUpdate(classified.id())).thenReturn(Optional.of(classified));

        assertThat(service.markDocumentClassified(classified.id())).isFalse();

        assertThat(classified.updatedAt()).isEqualTo(UPDATED_AT);
        verify(ingestionJobs, never()).save(any());
    }

    @Test
    void markDocumentClassifiedRejectsResultForFinishedJob() {
        final IngestionJob failed = job(JobStatus.FAILED, "Ingestion stalled", true, false);
        when(ingestionJobs.findByIdForUpdate(failed.id())).thenReturn(Optional.of(failed));

        assertThat(service.markDocumentClassified(failed.id())).isFalse();

        assertThat(failed.documentClassified()).isFalse();
        assertThat(failed.status()).isEqualTo(JobStatus.FAILED);
        verify(ingestionJobs, never()).save(any());
    }

    @Test
    void markDocumentClassifiedOfUnknownJobThrows() {
        final IngestionJobId unknown = IngestionJobId.generate();
        when(ingestionJobs.findByIdForUpdate(unknown)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.markDocumentClassified(unknown)).isInstanceOf(IllegalStateException.class);
        verify(ingestionJobs, never()).save(any());
    }

    @Test
    void stateChangesLoadTheJobWithARowLock() {
        final IngestionJob running = job(JobStatus.RUNNING, null);
        when(ingestionJobs.findByIdForUpdate(running.id())).thenReturn(Optional.of(running));

        service.markTextExtracted(running.id());
        service.complete(running.id());
        service.fail(FailIngestionJob.issue(running.id(), "late failure"));

        verify(ingestionJobs, times(3)).findByIdForUpdate(running.id());
        verify(ingestionJobs, never()).findById(any());
        assertThat(running.status()).isEqualTo(JobStatus.COMPLETED);
        assertThat(running.error()).isNull();
        assertThat(running.updatedAt()).isAfter(UPDATED_AT);
    }

    @Test
    void completeAfterConcurrentStallFailureLeavesItFailed() {
        // The locked load returns the state recovery committed, not the state the handler saw before.
        final IngestionJob failedByRecovery =
                job(JobStatus.FAILED, "Ingestion stalled at stage VECTOR_INDEXING after 3 recovery attempts");
        when(ingestionJobs.findByIdForUpdate(failedByRecovery.id())).thenReturn(Optional.of(failedByRecovery));

        service.complete(failedByRecovery.id());

        assertThat(failedByRecovery.status()).isEqualTo(JobStatus.FAILED);
        assertThat(failedByRecovery.updatedAt()).isEqualTo(UPDATED_AT);
    }

    @Test
    void completeOfUnknownJobThrows() {
        final IngestionJobId unknown = IngestionJobId.generate();
        when(ingestionJobs.findByIdForUpdate(unknown)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.complete(unknown)).isInstanceOf(IllegalStateException.class);
        verify(ingestionJobs, never()).save(any());
    }

    private IngestionJob job(final JobStatus status, final String error) {
        return job(status, error, false, false);
    }

    private IngestionJob job(final JobStatus status, final String error, final boolean textExtracted,
                             final boolean documentClassified) {
        return IngestionJob.empty()
                .id(IngestionJobId.generate())
                .documentId(documentId)
                .kbId(knowledgeBaseId)
                .status(status)
                .error(error)
                .textExtracted(textExtracted)
                .documentClassified(documentClassified)
                .updatedAt(UPDATED_AT)
                .create();
    }
}
