package io.github.hirannor.hexadocs.application.receipt.usecase;

import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobId;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;
import io.github.hirannor.hexadocs.infrastructure.aggregate.Command;
import io.github.hirannor.hexadocs.infrastructure.aggregate.CommandId;

public record ExtractReceipt(CommandId id, IngestionJobId ingestionJobId, DocumentId documentId,
                             KnowledgeBaseId knowledgeBaseId) implements Command {
    public static ExtractReceipt issue(final IngestionJobId ingestionJobId, final DocumentId documentId,
                                       final KnowledgeBaseId knowledgeBaseId) {
        return new ExtractReceipt(CommandId.generate(), ingestionJobId, documentId, knowledgeBaseId);
    }
}
