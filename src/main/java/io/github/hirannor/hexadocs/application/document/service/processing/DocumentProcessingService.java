package io.github.hirannor.hexadocs.application.document.service.processing;

import io.github.hirannor.hexadocs.application.document.service.FailureMessages;
import io.github.hirannor.hexadocs.application.document.usecase.DocumentProcessing;
import io.github.hirannor.hexadocs.application.document.usecase.ProcessDocument;
import io.github.hirannor.hexadocs.domain.document.Document;
import io.github.hirannor.hexadocs.domain.document.DocumentMetadataRepository;
import io.github.hirannor.hexadocs.domain.document.DocumentType;
import io.github.hirannor.hexadocs.infrastructure.messaging.MessagePublisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Routes a classified document to the {@link DocumentProcessingStrategy} of its recorded {@link DocumentType}. Media
 * type selects how text is extracted; document type selects how the extracted content is processed.
 * <p>
 * Every document type must have exactly one strategy. That is checked once, at startup, so a new document type
 * without a strategy fails fast instead of failing ingestion jobs. The type is read from the document rather than
 * from the event, so a redelivered or recovery re-driven {@code DocumentClassified} is routed the same way.
 * <p>
 * Selection runs without a database transaction and writes nothing itself. A failure to load the document or to run
 * the strategy publishes {@link DocumentProcessingFailed}; failures inside a strategy's own stage (for example vector
 * indexing) are published by that stage.
 */
@Service
class DocumentProcessingService implements DocumentProcessing {

    private static final Logger LOGGER = LoggerFactory.getLogger(DocumentProcessingService.class);

    private final DocumentMetadataRepository documents;
    private final MessagePublisher messages;
    private final Map<DocumentType, DocumentProcessingStrategy> strategies;

    DocumentProcessingService(final DocumentMetadataRepository documents, final MessagePublisher messages,
                              final List<DocumentProcessingStrategy> strategies) {
        this.documents = documents;
        this.messages = messages;
        this.strategies = byDocumentType(strategies);
    }

    @Override
    public void process(final ProcessDocument command) {
        try {
            final Document document = documents.findById(command.documentId())
                    .orElseThrow(() -> new IllegalStateException("Document not found: " + command.documentId()));

            final DocumentType documentType = document.documentType();

            final DocumentProcessingStrategy strategy = strategies.get(documentType);

            LOGGER.info("Document processing strategy selected | documentId={} | ingestionJobId={} | documentType={} "
                            + "| strategy={}", command.documentId().asText(), command.ingestionJobId().asText(),
                    documentType, strategy.getClass().getSimpleName());

            strategy.process(command);

        } catch (final Exception e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }

            LOGGER.error("Document processing failed | ingestionJobId={} | documentId={}",
                    command.ingestionJobId().asText(), command.documentId().asText(), e);

            messages.publish(DocumentProcessingFailed.record(command.ingestionJobId(), FailureMessages.of(e)));
        }
    }

    private static Map<DocumentType, DocumentProcessingStrategy> byDocumentType(
            final List<DocumentProcessingStrategy> strategies) {
        final Map<DocumentType, DocumentProcessingStrategy> byType = new EnumMap<>(DocumentType.class);

        for (final DocumentProcessingStrategy strategy : strategies) {
            final DocumentType documentType = strategy.documentType();

            if (documentType == null) {
                throw new IllegalStateException("Document processing strategy handles no document type: "
                        + strategy.getClass().getSimpleName());
            }

            final DocumentProcessingStrategy previous = byType.putIfAbsent(documentType, strategy);

            if (previous != null) {
                throw new IllegalStateException("Document type " + documentType + " is handled by both "
                        + previous.getClass().getSimpleName() + " and " + strategy.getClass().getSimpleName());
            }

            LOGGER.info("Document processing strategy registered | strategy={} | documentType={}",
                    strategy.getClass().getSimpleName(), documentType);
        }

        final List<DocumentType> missing = Arrays.stream(DocumentType.values())
                .filter(documentType -> !byType.containsKey(documentType))
                .toList();

        if (!missing.isEmpty()) {
            throw new IllegalStateException(
                    "No document processing strategy registered for document types: " + missing);
        }

        return byType;
    }
}
