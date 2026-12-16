package io.github.hirannor.hexadocs.application.knowledgebase.service;

import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobRepository;
import io.github.hirannor.hexadocs.domain.ingestionjob.JobStatus;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseRepository;
import io.github.hirannor.hexadocs.infrastructure.messaging.MessagePublisher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class KnowledgeBaseServiceTest {

    private final KnowledgeBaseId knowledgeBaseId = KnowledgeBaseId.generate();

    private IngestionJobRepository ingestionJobs;
    private KnowledgeBaseService service;

    @BeforeEach
    void setUp() {
        ingestionJobs = mock(IngestionJobRepository.class);
        service = new KnowledgeBaseService(mock(KnowledgeBaseRepository.class), ingestionJobs,
                mock(MessagePublisher.class));
    }

    @Test
    void readyDocumentCountCountsCompletedJobsOfTheKnowledgeBase() {
        when(ingestionJobs.countByKnowledgeBaseIdAndStatus(knowledgeBaseId, JobStatus.COMPLETED)).thenReturn(3L);

        assertThat(service.readyDocumentCount(knowledgeBaseId)).isEqualTo(3L);
    }

    @Test
    void readyDocumentCountIsZeroWithoutCompletedJobs() {
        assertThat(service.readyDocumentCount(knowledgeBaseId)).isZero();
    }
}
