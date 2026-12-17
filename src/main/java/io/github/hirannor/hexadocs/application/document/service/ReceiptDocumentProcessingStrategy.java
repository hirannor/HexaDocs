package io.github.hirannor.hexadocs.application.document.service;

import io.github.hirannor.hexadocs.application.document.usecase.DocumentVectorIndexing;
import io.github.hirannor.hexadocs.application.document.usecase.IndexDocument;
import io.github.hirannor.hexadocs.application.document.usecase.ProcessDocument;
import io.github.hirannor.hexadocs.domain.document.DocumentType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Processes {@link DocumentType#RECEIPT} documents. There is no structured receipt processing yet, so receipts are
 * indexed through the existing RAG pipeline and stay searchable in chat. This is the branch where structured receipt
 * extraction is to be added.
 */
@Component
class ReceiptDocumentProcessingStrategy implements DocumentProcessingStrategy {

    private static final Logger LOGGER = LoggerFactory.getLogger(ReceiptDocumentProcessingStrategy.class);

    private final DocumentVectorIndexing documentVectorIndexing;

    ReceiptDocumentProcessingStrategy(final DocumentVectorIndexing documentVectorIndexing) {
        this.documentVectorIndexing = documentVectorIndexing;
    }

    @Override
    public DocumentType documentType() {
        return DocumentType.RECEIPT;
    }

    @Override
    public void process(final ProcessDocument command) {
        LOGGER.info("Receipt processing: indexing through the RAG pipeline | documentId={} | ingestionJobId={}",
                command.documentId().asText(), command.ingestionJobId().asText());

        documentVectorIndexing.index(
                IndexDocument.issue(command.ingestionJobId(), command.knowledgeBaseId(), command.documentId()));
    }
}
