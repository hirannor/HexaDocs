package io.github.hirannor.hexadocs.application.knowledgebase.usecase;

import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;

/**
 * Provides the use case for querying how many documents of a knowledge base are ready to be asked about.
 */
public interface KnowledgeBaseReadiness {

    /**
     * Counts the documents of a knowledge base whose ingestion job is COMPLETED.
     * Documents that are still being ingested or whose ingestion failed are not counted.
     *
     * @param knowledgeBaseId the identifier of the knowledge base
     * @return the number of ready documents, 0 if there are none
     */
    long readyDocumentCount(final KnowledgeBaseId knowledgeBaseId);
}
