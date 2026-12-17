package io.github.hirannor.hexadocs.application.document.service.indexing;

import io.github.hirannor.hexadocs.application.document.usecase.IndexDocument;
import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobId;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;
import org.junit.jupiter.api.Test;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class DocumentVectorIndexingServiceTest {

    @Test
    void useCaseRunsTheIndexingStage() {
        final DocumentVectorIndexer indexer = mock(DocumentVectorIndexer.class);
        final DocumentVectorIndexingService service = new DocumentVectorIndexingService(indexer);
        final IndexDocument command = IndexDocument.issue(IngestionJobId.generate(), KnowledgeBaseId.generate(),
                DocumentId.generate());

        service.index(command);

        verify(indexer).index(command);
    }
}
