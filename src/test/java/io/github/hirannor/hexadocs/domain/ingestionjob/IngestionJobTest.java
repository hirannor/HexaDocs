package io.github.hirannor.hexadocs.domain.ingestionjob;

import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class IngestionJobTest {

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

        job.markTextExtracted();
        job.markTextExtracted();

        assertThat(job.textExtracted()).isTrue();
        assertThat(job.status()).isEqualTo(JobStatus.RUNNING);
    }

    @ParameterizedTest
    @EnumSource(value = JobStatus.class, names = {"COMPLETED", "FAILED"})
    void markTextExtractedOnFinishedJobIsNoOp(final JobStatus status) {
        final IngestionJob job = jobWithStatus(status);

        job.markTextExtracted();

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
                .create();
    }
}
