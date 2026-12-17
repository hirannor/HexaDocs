package io.github.hirannor.hexadocs.application.document.service.processing;

import io.github.hirannor.hexadocs.application.document.usecase.ProcessDocument;
import io.github.hirannor.hexadocs.domain.document.DocumentType;
import io.github.hirannor.hexadocs.infrastructure.messaging.MessagePublisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Processes {@link DocumentType#RECEIPT} documents by handing them over to the receipt context, which extracts and
 * stores their structured data. The hand-over is the {@link ReceiptProcessingRequested} event rather than a call, so
 * the document context depends on no use case of the receipt context; the receipt context's event handler starts the
 * extraction. Publishing again for the same job (redelivery, stall recovery) is safe, because the extraction is
 * idempotent.
 */
@Component
class ReceiptDocumentProcessingStrategy implements DocumentProcessingStrategy {

    private static final Logger LOGGER = LoggerFactory.getLogger(ReceiptDocumentProcessingStrategy.class);

    private final MessagePublisher messages;

    ReceiptDocumentProcessingStrategy(final MessagePublisher messages) {
        this.messages = messages;
    }

    @Override
    public DocumentType documentType() {
        return DocumentType.RECEIPT;
    }

    @Override
    public void process(final ProcessDocument command) {
        LOGGER.info("Receipt processing requested | documentId={} | ingestionJobId={}",
                command.documentId().asText(), command.ingestionJobId().asText());

        messages.publish(ReceiptProcessingRequested.record(command.ingestionJobId(), command.documentId(),
                command.knowledgeBaseId()));
    }
}
