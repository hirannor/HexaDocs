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

    @ParameterizedTest
    @EnumSource(value = JobStatus.class, names = {"PENDING", "COMPLETED", "FAILED"})
    void completeIsRejectedUnlessRunning(final JobStatus status) {
        final IngestionJob job = jobWithStatus(status);

        assertThatThrownBy(job::complete).isInstanceOf(IllegalStateException.class);
        assertThat(job.status()).isEqualTo(status);
    }

    @ParameterizedTest
    @EnumSource(value = JobStatus.class, names = {"PENDING", "COMPLETED", "FAILED"})
    void failIsRejectedUnlessRunning(final JobStatus status) {
        final IngestionJob job = jobWithStatus(status);

        assertThatThrownBy(() -> job.fail("boom")).isInstanceOf(IllegalStateException.class);
        assertThat(job.status()).isEqualTo(status);
        assertThat(job.error()).isNull();
    }

    private IngestionJob pendingJob() {
        return IngestionJob.create(StartIngestionJob.issue(documentId, knowledgeBaseId));
    }

    private IngestionJob jobWithStatus(final JobStatus status) {
        return IngestionJob.empty()
                .id(IngestionJobId.generate())
                .documentId(documentId)
                .kbId(knowledgeBaseId)
                .status(status)
                .create();
    }
}
