package io.github.hirannor.hexadocs.adapter.web.rest.knowledgebase.mapping;

import io.github.hirannor.hexadocs.adapter.web.rest.knowledgebase.KnowledgeBaseResponse;
import io.github.hirannor.hexadocs.application.knowledgebase.usecase.KnowledgeBaseReadiness;
import io.github.hirannor.hexadocs.domain.knowledgebase.CreateKnowledgeBase;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBase;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class KnowledgeBaseToResponseMapperTest {

    @Test
    void mapsIdNameAndReadyDocumentCount() {
        final KnowledgeBase knowledgeBase = KnowledgeBase.create(CreateKnowledgeBase.issue("Invoices"));
        final KnowledgeBaseReadiness readiness = mock(KnowledgeBaseReadiness.class);
        when(readiness.readyDocumentCount(knowledgeBase.id())).thenReturn(2L);

        final KnowledgeBaseResponse response = new KnowledgeBaseToResponseMapper(readiness).apply(knowledgeBase);

        assertThat(response.getId()).isEqualTo(knowledgeBase.id().asText());
        assertThat(response.getName()).isEqualTo("Invoices");
        assertThat(response.getReadyDocumentCount()).isEqualTo(2L);
    }

    @Test
    void newKnowledgeBaseHasNoReadyDocuments() {
        final KnowledgeBase knowledgeBase = KnowledgeBase.create(CreateKnowledgeBase.issue("Empty"));

        final KnowledgeBaseResponse response = new KnowledgeBaseToResponseMapper(mock(KnowledgeBaseReadiness.class))
                .apply(knowledgeBase);

        assertThat(response.getReadyDocumentCount()).isZero();
    }
}
