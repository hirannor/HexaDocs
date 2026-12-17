package io.github.hirannor.hexadocs.adapter.persistence.jpa.ingestionjob;

import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJob;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobId;
import io.github.hirannor.hexadocs.domain.ingestionjob.JobStatus;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class JpaIngestionJobRepositoryTest {

    private static final Instant CREATED_AT = Instant.parse("2026-12-16T10:00:00Z");
    private static final Instant UPDATED_AT = Instant.parse("2026-12-16T12:00:00Z");

    private IngestionJobSpringDataJpaRepository ingestionJobs;
    private JpaIngestionJobRepository repository;

    @BeforeEach
    void setUp() {
        ingestionJobs = mock(IngestionJobSpringDataJpaRepository.class);
        repository = new JpaIngestionJobRepository(ingestionJobs);
    }

    @Test
    void countByKnowledgeBaseIdAndStatusMapsIdAndStatus() {
        final KnowledgeBaseId knowledgeBaseId = KnowledgeBaseId.generate();
        when(ingestionJobs.countByKnowledgeBaseIdAndStatus(knowledgeBaseId.asText(), JobStatusEntity.COMPLETED))
                .thenReturn(4L);

        assertThat(repository.countByKnowledgeBaseIdAndStatus(knowledgeBaseId, JobStatus.COMPLETED)).isEqualTo(4L);
    }

    @Test
    void findByIdForUpdateUsesTheLockingQueryAndMapsProgress() {
        final IngestionJobEntity entity = entity(JobStatusEntity.RUNNING, 2);
        when(ingestionJobs.findForUpdateByIngestionJobId(entity.getIngestionJobId())).thenReturn(Optional.of(entity));

        final IngestionJob job = repository.findByIdForUpdate(IngestionJobId.from(entity.getIngestionJobId()))
                .orElseThrow();

        assertThat(job.status()).isEqualTo(JobStatus.RUNNING);
        assertThat(job.textExtracted()).isTrue();
        assertThat(job.documentClassified()).isTrue();
        assertThat(job.updatedAt()).isEqualTo(UPDATED_AT);
        assertThat(job.recoveryAttempts()).isEqualTo(2);
    }

    @Test
    void findStalledForUpdatePassesCutoffAndLimit() {
        final IngestionJobEntity first = entity(JobStatusEntity.RUNNING, 0);
        final IngestionJobEntity second = entity(JobStatusEntity.PENDING, 1);
        when(ingestionJobs.findStalledForUpdate(UPDATED_AT, 50)).thenReturn(List.of(first, second));

        final List<IngestionJob> stalled = repository.findStalledForUpdate(UPDATED_AT, 50);

        assertThat(stalled).extracting(job -> job.id().asText())
                .containsExactly(first.getIngestionJobId(), second.getIngestionJobId());
        assertThat(stalled).extracting(IngestionJob::status).containsExactly(JobStatus.RUNNING, JobStatus.PENDING);
    }

    @Test
    void saveOfExistingJobWritesProgressAndKeepsCreatedAt() {
        final IngestionJobEntity entity = entity(JobStatusEntity.RUNNING, 0);
        entity.setDocumentClassified(false);
        when(ingestionJobs.findByIngestionJobId(entity.getIngestionJobId())).thenReturn(Optional.of(entity));
        final IngestionJob job = IngestionJob.empty().id(IngestionJobId.from(entity.getIngestionJobId()))
                .documentId(DocumentId.from(entity.getDocumentId()))
                .kbId(KnowledgeBaseId.from(entity.getKnowledgeBaseId())).status(JobStatus.RUNNING)
                .textExtracted(true).updatedAt(UPDATED_AT).recoveryAttempts(0).create();

        job.recordRecoveryAttempt();
        job.markDocumentClassified();
        repository.save(job);

        verify(ingestionJobs).saveAndFlush(entity);
        assertThat(entity.isDocumentClassified()).isTrue();
        assertThat(entity.getRecoveryAttempts()).isEqualTo(1);
        assertThat(entity.getUpdatedAt()).isEqualTo(job.updatedAt()).isAfter(UPDATED_AT);
        assertThat(entity.createdAt()).isEqualTo(CREATED_AT);
    }

    @Test
    void saveOfNewJobSetsCreatedAt() {
        when(ingestionJobs.findByIngestionJobId(any())).thenReturn(Optional.empty());
        final IngestionJob job = IngestionJob.empty().id(IngestionJobId.generate()).documentId(DocumentId.generate())
                .kbId(KnowledgeBaseId.generate()).status(JobStatus.RUNNING).updatedAt(UPDATED_AT).create();

        repository.save(job);

        final ArgumentCaptor<IngestionJobEntity> saved = ArgumentCaptor.forClass(IngestionJobEntity.class);
        verify(ingestionJobs).saveAndFlush(saved.capture());
        assertThat(saved.getValue().createdAt()).isNotNull();
        assertThat(saved.getValue().getUpdatedAt()).isEqualTo(UPDATED_AT);
        assertThat(saved.getValue().getRecoveryAttempts()).isZero();
        assertThat(saved.getValue().isDocumentClassified()).isFalse();
    }

    private static IngestionJobEntity entity(final JobStatusEntity status, final int recoveryAttempts) {
        final IngestionJobEntity entity = new IngestionJobEntity();
        entity.setIngestionJobId(IngestionJobId.generate().asText());
        entity.setDocumentId(DocumentId.generate().asText());
        entity.setKnowledgeBaseId(KnowledgeBaseId.generate().asText());
        entity.setStatus(status);
        entity.setTextExtracted(true);
        entity.setDocumentClassified(true);
        entity.setCreatedAt(CREATED_AT);
        entity.setUpdatedAt(UPDATED_AT);
        entity.setRecoveryAttempts(recoveryAttempts);
        return entity;
    }
}
