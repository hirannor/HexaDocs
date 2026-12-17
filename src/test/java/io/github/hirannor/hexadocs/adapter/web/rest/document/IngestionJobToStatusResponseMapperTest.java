package io.github.hirannor.hexadocs.adapter.web.rest.document;

import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJob;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobId;
import io.github.hirannor.hexadocs.domain.ingestionjob.JobStatus;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class IngestionJobToStatusResponseMapperTest {

    private final DocumentId documentId = DocumentId.generate();
    private final IngestionJobToStatusResponseMapper mapper = new IngestionJobToStatusResponseMapper(documentId);

    private IngestionJob job(final JobStatus status, final boolean textExtracted, final String error) {
        return job(status, textExtracted, false, error);
    }

    private IngestionJob job(final JobStatus status, final boolean textExtracted, final boolean documentClassified,
                             final String error) {
        return IngestionJob.empty().id(IngestionJobId.generate()).documentId(documentId)
                .kbId(KnowledgeBaseId.generate()).status(status).textExtracted(textExtracted)
                .documentClassified(documentClassified).error(error).updatedAt(Instant.now()).create();
    }

    @Test
    void documentWithoutJobIsQueued() {
        final var response = mapper.apply(Optional.empty());

        assertThat(response.state()).isEqualTo("QUEUED");
        assertThat(response.finished()).isFalse();
        assertThat(response.documentId()).isEqualTo(documentId.asText());
    }

    @Test
    void pendingJobIsQueued() {
        assertThat(mapper.apply(Optional.of(job(JobStatus.PENDING, false, null))).state()).isEqualTo("QUEUED");
    }

    @Test
    void runningJobReportsItsStage() {
        assertThat(mapper.apply(Optional.of(job(JobStatus.RUNNING, false, false, null))).state())
                .isEqualTo("EXTRACTING");
        assertThat(mapper.apply(Optional.of(job(JobStatus.RUNNING, true, false, null))).state())
                .isEqualTo("CLASSIFYING");
        assertThat(mapper.apply(Optional.of(job(JobStatus.RUNNING, true, true, null))).state())
                .isEqualTo("INDEXING");
    }

    @Test
    void runningStateIsNotFinished() {
        final var response = mapper.apply(Optional.of(job(JobStatus.RUNNING, true, false, null)));

        assertThat(response.finished()).isFalse();
        assertThat(response.error()).isNull();
    }

    @Test
    void completedJobIsFinished() {
        final var response = mapper.apply(Optional.of(job(JobStatus.COMPLETED, true, null)));

        assertThat(response.state()).isEqualTo("COMPLETED");
        assertThat(response.finished()).isTrue();
        assertThat(response.error()).isNull();
    }

    @Test
    void failedJobIsFinishedAndCarriesTheError() {
        final var response = mapper.apply(Optional.of(job(JobStatus.FAILED, false, "OCR failed")));

        assertThat(response.state()).isEqualTo("FAILED");
        assertThat(response.finished()).isTrue();
        assertThat(response.error()).isEqualTo("OCR failed");
    }
}
