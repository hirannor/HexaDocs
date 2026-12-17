package io.github.hirannor.hexadocs.application.document.service.classification;

import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobId;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;
import io.github.hirannor.hexadocs.infrastructure.aggregate.ApplicationEvent;
import io.github.hirannor.hexadocs.infrastructure.messaging.MessageId;

/**
 * The document's type has been recorded. The type itself is read from the document, so stall recovery can re-publish
 * this event from the job alone.
 */
public record DocumentClassified(MessageId id, IngestionJobId ingestionJobId, DocumentId documentId,
                                 KnowledgeBaseId knowledgeBaseId) implements ApplicationEvent {
    public static DocumentClassified record(final IngestionJobId ingestionJobId, final DocumentId documentId,
                                            final KnowledgeBaseId knowledgeBaseId) {
        return new DocumentClassified(MessageId.generate(), ingestionJobId, documentId, knowledgeBaseId);
    }
}
