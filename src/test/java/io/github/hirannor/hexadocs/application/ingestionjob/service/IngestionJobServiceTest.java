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

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class IngestionJobServiceTest {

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
        when(ingestionJobs.findById(completed.id())).thenReturn(Optional.of(completed));

        service.fail(FailIngestionJob.issue(completed.id(), "duplicate run failed"));

        assertThat(completed.status()).isEqualTo(JobStatus.COMPLETED);
        assertThat(completed.error()).isNull();
        verify(messages, never()).publish(any());
    }

    @Test
    void completeOnFailedJobLeavesItFailed() {
        final IngestionJob failed = job(JobStatus.FAILED, "original error");
        when(ingestionJobs.findById(failed.id())).thenReturn(Optional.of(failed));

        service.complete(failed.id());

        assertThat(failed.status()).isEqualTo(JobStatus.FAILED);
        assertThat(failed.error()).isEqualTo("original error");
        verify(messages, never()).publish(any());
    }

    @Test
    void markTextExtractedSavesOnlyOnFirstCall() {
        final IngestionJob running = job(JobStatus.RUNNING, null);
        when(ingestionJobs.findById(running.id())).thenReturn(Optional.of(running));

        service.markTextExtracted(running.id());
        service.markTextExtracted(running.id());

        assertThat(running.textExtracted()).isTrue();
        verify(ingestionJobs).save(running);
    }

    private IngestionJob job(final JobStatus status, final String error) {
        return IngestionJob.empty()
                .id(IngestionJobId.generate())
                .documentId(documentId)
                .kbId(knowledgeBaseId)
                .status(status)
                .error(error)
                .create();
    }
}
