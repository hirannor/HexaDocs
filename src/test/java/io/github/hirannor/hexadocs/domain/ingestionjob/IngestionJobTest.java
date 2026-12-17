package io.github.hirannor.hexadocs.domain.ingestionjob;

import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class IngestionJobTest {

    private static final Instant UPDATED_AT = Instant.parse("2026-12-16T12:00:00Z");

    private final DocumentId documentId = DocumentId.generate();
    private final KnowledgeBaseId knowledgeBaseId = KnowledgeBaseId.generate();

    @Test
    void createStartsPendingWithoutEventsOrError() {
        final IngestionJob job = IngestionJob.create(StartIngestionJob.issue(documentId, knowledgeBaseId));

        assertThat(job.id()).isNotNull();
        assertThat(job.documentId()).isEqualTo(documentId);
        assertThat(job.knowledgeBaseId()).isEqualTo(knowledgeBaseId);
        assertThat(job.status()).isEqualTo(JobStatus.PENDING);
        assertThat(job.error()).isNull();
        assertThat(job.events()).isEmpty();
    }

    @Test
    void startMovesToRunningAndRaisesIngestionJobStarted() {
        final IngestionJob job = pendingJob();

        job.start();

        assertThat(job.status()).isEqualTo(JobStatus.RUNNING);
        assertThat(job.events()).singleElement().isInstanceOfSatisfying(IngestionJobStarted.class, event -> {
            assertThat(event.jobId()).isEqualTo(job.id());
            assertThat(event.documentId()).isEqualTo(documentId);
            assertThat(event.knowledgeBaseId()).isEqualTo(knowledgeBaseId);
        });
    }

    @Test
    void clearEventsRemovesRaisedEvents() {
        final IngestionJob job = pendingJob();
        job.start();

        job.clearEvents();

        assertThat(job.events()).isEmpty();
    }

    @Test
    void startThenCompleteMovesToCompleted() {
        final IngestionJob job = pendingJob();
        job.start();
        job.clearEvents();

        job.complete();

        assertThat(job.status()).isEqualTo(JobStatus.COMPLETED);
        assertThat(job.error()).isNull();
        assertThat(job.events()).isEmpty();
    }

    @Test
    void startThenFailMovesToFailedAndKeepsError() {
        final IngestionJob job = pendingJob();
        job.start();
        job.clearEvents();

        job.fail("extraction failed");

        assertThat(job.status()).isEqualTo(JobStatus.FAILED);
        assertThat(job.error()).isEqualTo("extraction failed");
        assertThat(job.events()).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(value = JobStatus.class, names = {"RUNNING", "COMPLETED", "FAILED"})
    void startIsRejectedUnlessPending(final JobStatus status) {
        final IngestionJob job = jobWithStatus(status);

        assertThatThrownBy(job::start).isInstanceOf(IllegalStateException.class);
        assertThat(job.status()).isEqualTo(status);
        assertThat(job.events()).isEmpty();
    }

    @Test
    void completeIsRejectedWhenPending() {
        final IngestionJob job = jobWithStatus(JobStatus.PENDING);

        assertThatThrownBy(job::complete).isInstanceOf(IllegalStateException.class);
        assertThat(job.status()).isEqualTo(JobStatus.PENDING);
    }

    @Test
    void failIsRejectedWhenPending() {
        final IngestionJob job = jobWithStatus(JobStatus.PENDING);

        assertThatThrownBy(() -> job.fail("boom")).isInstanceOf(IllegalStateException.class);
        assertThat(job.status()).isEqualTo(JobStatus.PENDING);
        assertThat(job.error()).isNull();
    }

    @Test
    void completeOnCompletedJobIsNoOp() {
        final IngestionJob job = jobWithStatus(JobStatus.COMPLETED);

        job.complete();

        assertThat(job.status()).isEqualTo(JobStatus.COMPLETED);
        assertThat(job.error()).isNull();
        assertThat(job.events()).isEmpty();
    }

    @Test
    void completeOnFailedJobIsNoOp() {
        final IngestionJob job = jobWithStatus(JobStatus.FAILED, "original error");

        job.complete();

        assertThat(job.status()).isEqualTo(JobStatus.FAILED);
        assertThat(job.error()).isEqualTo("original error");
    }

    @Test
    void markTextExtractedIsIdempotentWhileRunning() {
        final IngestionJob job = jobWithStatus(JobStatus.RUNNING);

        assertThat(job.markTextExtracted()).isTrue();
        assertThat(job.markTextExtracted()).isFalse();

        assertThat(job.textExtracted()).isTrue();
        assertThat(job.status()).isEqualTo(JobStatus.RUNNING);
    }

    @ParameterizedTest
    @EnumSource(value = JobStatus.class, names = {"COMPLETED", "FAILED"})
    void markTextExtractedOnFinishedJobIsNoOp(final JobStatus status) {
        final IngestionJob job = jobWithStatus(status);

        assertThat(job.markTextExtracted()).isFalse();

        assertThat(job.textExtracted()).isFalse();
        assertThat(job.status()).isEqualTo(status);
    }

    @Test
    void markTextExtractedIsRejectedWhenPending() {
        final IngestionJob job = jobWithStatus(JobStatus.PENDING);

        assertThatThrownBy(job::markTextExtracted).isInstanceOf(IllegalStateException.class);
        assertThat(job.textExtracted()).isFalse();
    }

    @Test
    void failOnFailedJobKeepsOriginalError() {
        final IngestionJob job = jobWithStatus(JobStatus.FAILED, "original error");

        job.fail("duplicate error");

        assertThat(job.status()).isEqualTo(JobStatus.FAILED);
        assertThat(job.error()).isEqualTo("original error");
    }

    @Test
    void failOnCompletedJobIsNoOp() {
        final IngestionJob job = jobWithStatus(JobStatus.COMPLETED);

        job.fail("duplicate run failed");

        assertThat(job.status()).isEqualTo(JobStatus.COMPLETED);
        assertThat(job.error()).isNull();
    }

    @ParameterizedTest
    @EnumSource(value = JobStatus.class, names = {"COMPLETED", "FAILED"})
    void isFinishedForTerminalStatuses(final JobStatus status) {
        assertThat(jobWithStatus(status).isFinished()).isTrue();
    }

    @ParameterizedTest
    @EnumSource(value = JobStatus.class, names = {"PENDING", "RUNNING"})
    void isNotFinishedForActiveStatuses(final JobStatus status) {
        assertThat(jobWithStatus(status).isFinished()).isFalse();
    }

    @Test
    void createRecordsActivityWithoutRecoveryAttempts() {
        final Instant before = Instant.now();

        final IngestionJob job = pendingJob();

        assertThat(job.updatedAt()).isBetween(before, Instant.now());
        assertThat(job.recoveryAttempts()).isZero();
    }

    @Test
    void stateChangesRecordActivity() {
        final IngestionJob job = jobWithStatus(JobStatus.RUNNING);

        job.markTextExtracted();
        assertThat(job.updatedAt()).isAfter(UPDATED_AT);

        final IngestionJob completed = jobWithStatus(JobStatus.RUNNING);
        completed.complete();
        assertThat(completed.updatedAt()).isAfter(UPDATED_AT);

        final IngestionJob failed = jobWithStatus(JobStatus.RUNNING);
        failed.fail("boom");
        assertThat(failed.updatedAt()).isAfter(UPDATED_AT);

        final IngestionJob started = jobWithStatus(JobStatus.PENDING);
        started.start();
        assertThat(started.updatedAt()).isAfter(UPDATED_AT);
    }

    @Test
    void noOpsDoNotRecordActivity() {
        final IngestionJob extracted = jobWithStatus(JobStatus.RUNNING);
        extracted.markTextExtracted();
        final Instant firstExtraction = extracted.updatedAt();

        extracted.markTextExtracted();

        assertThat(extracted.updatedAt()).isEqualTo(firstExtraction);

        final IngestionJob completed = jobWithStatus(JobStatus.COMPLETED);
        completed.complete();
        completed.fail("late failure");
        completed.markTextExtracted();

        assertThat(completed.updatedAt()).isEqualTo(UPDATED_AT);
    }

    @Test
    void recordRecoveryAttemptCountsAndRecordsActivity() {
        final IngestionJob job = jobWithStatus(JobStatus.RUNNING);

        job.recordRecoveryAttempt();
        job.recordRecoveryAttempt();

        assertThat(job.recoveryAttempts()).isEqualTo(2);
        assertThat(job.updatedAt()).isAfter(UPDATED_AT);
        assertThat(job.status()).isEqualTo(JobStatus.RUNNING);
        assertThat(job.events()).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(value = JobStatus.class, names = {"COMPLETED", "FAILED"})
    void recordRecoveryAttemptIsRejectedForFinishedJob(final JobStatus status) {
        final IngestionJob job = jobWithStatus(status);

        assertThatThrownBy(job::recordRecoveryAttempt).isInstanceOf(IllegalStateException.class);
        assertThat(job.recoveryAttempts()).isZero();
        assertThat(job.updatedAt()).isEqualTo(UPDATED_AT);
    }

    @ParameterizedTest
    @EnumSource(value = JobStatus.class, names = {"PENDING", "RUNNING"})
    void unfinishedJobIsStalledOnlyWhenInactiveSinceCutoff(final JobStatus status) {
        final IngestionJob job = jobWithStatus(status);

        assertThat(job.isStalled(UPDATED_AT.plusSeconds(1))).isTrue();
        assertThat(job.isStalled(UPDATED_AT)).isFalse();
        assertThat(job.isStalled(UPDATED_AT.minusSeconds(1))).isFalse();
    }

    @ParameterizedTest
    @EnumSource(value = JobStatus.class, names = {"COMPLETED", "FAILED"})
    void finishedJobIsNeverStalled(final JobStatus status) {
        assertThat(jobWithStatus(status).isStalled(UPDATED_AT.plusSeconds(3600))).isFalse();
    }

    @Test
    void currentStageFollowsProgress() {
        assertThat(jobWithStatus(JobStatus.PENDING).currentStage()).isEqualTo(IngestionStage.JOB_START);

        final IngestionJob running = jobWithStatus(JobStatus.RUNNING);
        assertThat(running.currentStage()).isEqualTo(IngestionStage.TEXT_EXTRACTION);

        running.markTextExtracted();
        assertThat(running.currentStage()).isEqualTo(IngestionStage.DOCUMENT_CLASSIFICATION);

        running.markDocumentClassified();
        assertThat(running.currentStage()).isEqualTo(IngestionStage.VECTOR_INDEXING);
    }

    @Test
    void createStartsWithoutProgress() {
        final IngestionJob job = pendingJob();

        assertThat(job.textExtracted()).isFalse();
        assertThat(job.documentClassified()).isFalse();
    }

    @Test
    void markDocumentClassifiedIsIdempotentAndRecordsActivityOnce() {
        final IngestionJob job = jobWithStatus(JobStatus.RUNNING);
        job.markTextExtracted();

        assertThat(job.markDocumentClassified()).isTrue();
        final Instant firstClassification = job.updatedAt();
        assertThat(job.markDocumentClassified()).isFalse();

        assertThat(job.documentClassified()).isTrue();
        assertThat(firstClassification).isAfter(UPDATED_AT);
        assertThat(job.updatedAt()).isEqualTo(firstClassification);
        assertThat(job.status()).isEqualTo(JobStatus.RUNNING);
        assertThat(job.events()).isEmpty();
    }

    @Test
    void markDocumentClassifiedIsRejectedBeforeTextExtraction() {
        final IngestionJob job = jobWithStatus(JobStatus.RUNNING);

        assertThatThrownBy(job::markDocumentClassified).isInstanceOf(IllegalStateException.class);
        assertThat(job.documentClassified()).isFalse();
        assertThat(job.updatedAt()).isEqualTo(UPDATED_AT);
    }

    @Test
    void markDocumentClassifiedIsRejectedWhenPending() {
        final IngestionJob job = jobWithStatus(JobStatus.PENDING);

        assertThatThrownBy(job::markDocumentClassified).isInstanceOf(IllegalStateException.class);
        assertThat(job.documentClassified()).isFalse();
    }

    @ParameterizedTest
    @EnumSource(value = JobStatus.class, names = {"COMPLETED", "FAILED"})
    void markDocumentClassifiedOnFinishedJobIsNoOp(final JobStatus status) {
        final IngestionJob job = jobWithStatus(status);

        assertThat(job.markDocumentClassified()).isFalse();

        assertThat(job.documentClassified()).isFalse();
        assertThat(job.status()).isEqualTo(status);
        assertThat(job.updatedAt()).isEqualTo(UPDATED_AT);
    }

    @Test
    void createStartsWithoutStoredStructuredData() {
        assertThat(pendingJob().structuredDataStored()).isFalse();
    }

    @Test
    void markStructuredDataStoredIsIdempotentAndRecordsActivityOnce() {
        final IngestionJob job = jobWithStatus(JobStatus.RUNNING);
        job.markTextExtracted();
        job.markDocumentClassified();

        assertThat(job.markStructuredDataStored()).isTrue();
        final Instant firstStore = job.updatedAt();
        assertThat(job.markStructuredDataStored()).isFalse();

        assertThat(job.structuredDataStored()).isTrue();
        assertThat(job.updatedAt()).isEqualTo(firstStore);
        assertThat(job.status()).isEqualTo(JobStatus.RUNNING);
        assertThat(job.events()).isEmpty();
    }

    @Test
    void storedStructuredDataKeepsTheStageThatIsReDrivenWithTheClassificationEvent() {
        final IngestionJob job = jobWithStatus(JobStatus.RUNNING);
        job.markTextExtracted();
        job.markDocumentClassified();

        job.markStructuredDataStored();

        assertThat(job.currentStage()).isEqualTo(IngestionStage.VECTOR_INDEXING);
    }

    @Test
    void markStructuredDataStoredIsRejectedBeforeClassification() {
        final IngestionJob job = jobWithStatus(JobStatus.RUNNING);
        job.markTextExtracted();

        assertThatThrownBy(job::markStructuredDataStored).isInstanceOf(IllegalStateException.class);
        assertThat(job.structuredDataStored()).isFalse();
    }

    @Test
    void markStructuredDataStoredIsRejectedWhenPending() {
        assertThatThrownBy(jobWithStatus(JobStatus.PENDING)::markStructuredDataStored)
                .isInstanceOf(IllegalStateException.class);
    }

    @ParameterizedTest
    @EnumSource(value = JobStatus.class, names = {"COMPLETED", "FAILED"})
    void markStructuredDataStoredOnFinishedJobIsNoOp(final JobStatus status) {
        final IngestionJob job = jobWithStatus(status);

        assertThat(job.markStructuredDataStored()).isFalse();

        assertThat(job.structuredDataStored()).isFalse();
        assertThat(job.status()).isEqualTo(status);
        assertThat(job.updatedAt()).isEqualTo(UPDATED_AT);
    }

    @ParameterizedTest
    @EnumSource(value = JobStatus.class, names = {"COMPLETED", "FAILED"})
    void currentStageIsRejectedForFinishedJob(final JobStatus status) {
        assertThatThrownBy(jobWithStatus(status)::currentStage).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void negativeRecoveryAttemptsAreRejected() {
        assertThatThrownBy(() -> IngestionJob.empty().id(IngestionJobId.generate()).documentId(documentId)
                .kbId(knowledgeBaseId).status(JobStatus.RUNNING).updatedAt(UPDATED_AT).recoveryAttempts(-1).create())
                .isInstanceOf(IllegalArgumentException.class);
    }

    private IngestionJob pendingJob() {
        return IngestionJob.create(StartIngestionJob.issue(documentId, knowledgeBaseId));
    }

    private IngestionJob jobWithStatus(final JobStatus status) {
        return jobWithStatus(status, null);
    }

    private IngestionJob jobWithStatus(final JobStatus status, final String error) {
        return IngestionJob.empty()
                .id(IngestionJobId.generate())
                .documentId(documentId)
                .kbId(knowledgeBaseId)
                .status(status)
                .error(error)
                .updatedAt(UPDATED_AT)
                .create();
    }
}
