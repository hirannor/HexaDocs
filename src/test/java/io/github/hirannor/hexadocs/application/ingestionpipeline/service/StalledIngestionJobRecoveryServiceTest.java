package io.github.hirannor.hexadocs.application.ingestionpipeline.service;

import io.github.hirannor.hexadocs.application.document.service.classification.DocumentClassified;
import io.github.hirannor.hexadocs.application.document.service.extraction.DocumentTextExtracted;
import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJob;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobId;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobRepository;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobStarted;
import io.github.hirannor.hexadocs.domain.ingestionjob.JobStatus;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;
import io.github.hirannor.hexadocs.infrastructure.messaging.Message;
import io.github.hirannor.hexadocs.infrastructure.messaging.MessagePublisher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class StalledIngestionJobRecoveryServiceTest {

    private static final Duration STALL_THRESHOLD = Duration.ofMinutes(30);
    private static final int MAX_ATTEMPTS = 3;

    private final DocumentId documentId = DocumentId.generate();
    private final KnowledgeBaseId knowledgeBaseId = KnowledgeBaseId.generate();
    private final Instant stale = Instant.now().minus(STALL_THRESHOLD).minusSeconds(60);

    private IngestionJobRepository ingestionJobs;
    private MessagePublisher messages;
    private StalledIngestionJobRecoveryService service;

    @BeforeEach
    void setUp() {
        ingestionJobs = mock(IngestionJobRepository.class);
        messages = mock(MessagePublisher.class);
        service = new StalledIngestionJobRecoveryService(ingestionJobs, messages,
                new IngestionRecoveryProperties(STALL_THRESHOLD, Duration.ofMinutes(1), MAX_ATTEMPTS));
    }

    @Test
    void claimsOneBatchOfJobsInactiveForLongerThanTheThreshold() {
        when(ingestionJobs.findStalledForUpdate(any(), anyInt())).thenReturn(List.of());

        final Instant before = Instant.now();
        service.recoverStalled();

        final ArgumentCaptor<Instant> cutoff = ArgumentCaptor.forClass(Instant.class);
        verify(ingestionJobs).findStalledForUpdate(cutoff.capture(),
                eq(StalledIngestionJobRecoveryService.BATCH_SIZE));
        assertThat(cutoff.getValue()).isBetween(before.minus(STALL_THRESHOLD), Instant.now().minus(STALL_THRESHOLD));
    }

    @Test
    void textExtractionStageIsRedrivenWithIngestionJobStarted() {
        final IngestionJob job = job(JobStatus.RUNNING, false, 0);
        givenClaimed(job);

        service.recoverStalled();

        assertThat(job.recoveryAttempts()).isEqualTo(1);
        assertThat(job.updatedAt()).isAfter(stale);
        assertThat(job.status()).isEqualTo(JobStatus.RUNNING);
        final InOrder order = inOrder(ingestionJobs, messages);
        order.verify(ingestionJobs).save(job);
        order.verify(messages).publish(any(IngestionJobStarted.class));
        assertThat(publishedMessage()).isInstanceOfSatisfying(IngestionJobStarted.class, event -> {
            assertThat(event.jobId()).isEqualTo(job.id());
            assertThat(event.documentId()).isEqualTo(documentId);
            assertThat(event.knowledgeBaseId()).isEqualTo(knowledgeBaseId);
        });
    }

    @Test
    void documentClassificationStageIsRedrivenWithDocumentTextExtracted() {
        final IngestionJob job = job(JobStatus.RUNNING, true, false, 1);
        givenClaimed(job);

        service.recoverStalled();

        assertThat(job.recoveryAttempts()).isEqualTo(2);
        verify(ingestionJobs).save(job);
        assertThat(publishedMessage()).isInstanceOfSatisfying(DocumentTextExtracted.class, event -> {
            assertThat(event.ingestionJobId()).isEqualTo(job.id());
            assertThat(event.document()).isEqualTo(documentId);
            assertThat(event.knowledgeBaseId()).isEqualTo(knowledgeBaseId);
        });
    }

    @Test
    void vectorIndexingStageIsRedrivenWithDocumentClassified() {
        final IngestionJob job = job(JobStatus.RUNNING, true, true, 1);
        givenClaimed(job);

        service.recoverStalled();

        assertThat(job.recoveryAttempts()).isEqualTo(2);
        verify(ingestionJobs).save(job);
        assertThat(publishedMessage()).isInstanceOfSatisfying(DocumentClassified.class, event -> {
            assertThat(event.ingestionJobId()).isEqualTo(job.id());
            assertThat(event.documentId()).isEqualTo(documentId);
            assertThat(event.knowledgeBaseId()).isEqualTo(knowledgeBaseId);
        });
    }

    @Test
    void jobStartStageStartsTheJobAndPublishesItsEvent() {
        final IngestionJob job = job(JobStatus.PENDING, false, 0);
        givenClaimed(job);

        service.recoverStalled();

        assertThat(job.status()).isEqualTo(JobStatus.RUNNING);
        assertThat(job.recoveryAttempts()).isEqualTo(1);
        assertThat(job.events()).isEmpty();
        final InOrder order = inOrder(ingestionJobs, messages);
        order.verify(ingestionJobs).save(job);
        order.verify(messages).publish(any(IngestionJobStarted.class));
        assertThat(publishedMessage()).isInstanceOfSatisfying(IngestionJobStarted.class,
                event -> assertThat(event.jobId()).isEqualTo(job.id()));
    }

    @Test
    void neverStartedJobIsStartedEvenAtTheLimitBecauseItCannotBeFailed() {
        final IngestionJob job = job(JobStatus.PENDING, false, MAX_ATTEMPTS);
        givenClaimed(job);

        service.recoverStalled();

        assertThat(job.status()).isEqualTo(JobStatus.RUNNING);
        verify(messages).publish(any(IngestionJobStarted.class));
    }

    @Test
    void jobAtTheLimitIsFailedWithoutRedrive() {
        final IngestionJob job = job(JobStatus.RUNNING, true, true, MAX_ATTEMPTS);
        givenClaimed(job);

        service.recoverStalled();

        assertThat(job.status()).isEqualTo(JobStatus.FAILED);
        assertThat(job.error()).isEqualTo("Ingestion stalled at stage VECTOR_INDEXING after 3 recovery attempts");
        assertThat(job.recoveryAttempts()).isEqualTo(MAX_ATTEMPTS);
        verify(ingestionJobs).save(job);
        verify(messages, never()).publish(any());
    }

    @Test
    void textExtractionStallAtTheLimitNamesItsStage() {
        final IngestionJob job = job(JobStatus.RUNNING, false, MAX_ATTEMPTS);
        givenClaimed(job);

        service.recoverStalled();

        assertThat(job.error()).isEqualTo("Ingestion stalled at stage TEXT_EXTRACTION after 3 recovery attempts");
    }

    @Test
    void documentClassificationStallAtTheLimitNamesItsStage() {
        final IngestionJob job = job(JobStatus.RUNNING, true, false, MAX_ATTEMPTS);
        givenClaimed(job);

        service.recoverStalled();

        assertThat(job.status()).isEqualTo(JobStatus.FAILED);
        assertThat(job.error())
                .isEqualTo("Ingestion stalled at stage DOCUMENT_CLASSIFICATION after 3 recovery attempts");
        verify(messages, never()).publish(any());
    }

    @Test
    void recoveryIsBoundedByTheMaximumAttemptsOverTheJobsLifetime() {
        IngestionJob persisted = job(JobStatus.RUNNING, false, 0);

        for (int run = 0; run < MAX_ATTEMPTS + 3; run++) {
            // Each run loads the persisted state again, stale as after a full threshold without progress.
            final IngestionJob claimed = job(persisted.id(), persisted.status(), persisted.textExtracted(),
                    persisted.documentClassified(), persisted.recoveryAttempts(), persisted.error(), stale);
            when(ingestionJobs.findStalledForUpdate(any(), anyInt()))
                    .thenReturn(claimed.isFinished() ? List.of() : List.of(claimed));

            service.recoverStalled();

            persisted = claimed;
        }

        verify(messages, times(MAX_ATTEMPTS)).publish(any(IngestionJobStarted.class));
        assertThat(persisted.status()).isEqualTo(JobStatus.FAILED);
        assertThat(persisted.recoveryAttempts()).isEqualTo(MAX_ATTEMPTS);
    }

    @Test
    void jobsNotStalledByTheirOwnStateAreLeftUntouched() {
        final IngestionJob fresh = job(IngestionJobId.generate(), JobStatus.RUNNING, false, false, 0, null,
                Instant.now());
        final IngestionJob completed = job(JobStatus.COMPLETED, true, 0);
        final IngestionJob failed = job(JobStatus.FAILED, false, 0);
        givenClaimed(fresh, completed, failed);

        service.recoverStalled();

        assertThat(fresh.recoveryAttempts()).isZero();
        assertThat(completed.status()).isEqualTo(JobStatus.COMPLETED);
        assertThat(completed.updatedAt()).isEqualTo(stale);
        assertThat(failed.updatedAt()).isEqualTo(stale);
        verify(ingestionJobs, never()).save(any());
        verify(messages, never()).publish(any());
    }

    private void givenClaimed(final IngestionJob... jobs) {
        when(ingestionJobs.findStalledForUpdate(any(), anyInt())).thenReturn(List.of(jobs));
    }

    private Message publishedMessage() {
        final ArgumentCaptor<Message> published = ArgumentCaptor.forClass(Message.class);
        verify(messages).publish(published.capture());
        return published.getValue();
    }

    private IngestionJob job(final JobStatus status, final boolean textExtracted, final int recoveryAttempts) {
        return job(status, textExtracted, false, recoveryAttempts);
    }

    private IngestionJob job(final JobStatus status, final boolean textExtracted, final boolean documentClassified,
                             final int recoveryAttempts) {
        return job(IngestionJobId.generate(), status, textExtracted, documentClassified, recoveryAttempts, null,
                stale);
    }

    private IngestionJob job(final IngestionJobId id, final JobStatus status, final boolean textExtracted,
                             final boolean documentClassified, final int recoveryAttempts, final String error,
                             final Instant updatedAt) {
        return IngestionJob.empty()
                .id(id)
                .documentId(documentId)
                .kbId(knowledgeBaseId)
                .status(status)
                .error(error)
                .textExtracted(textExtracted)
                .documentClassified(documentClassified)
                .recoveryAttempts(recoveryAttempts)
                .updatedAt(updatedAt)
                .create();
    }
}
