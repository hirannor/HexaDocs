package io.github.hirannor.hexadocs.application.document.service.extraction;

import io.github.hirannor.hexadocs.application.document.port.extraction.ExtractedPage;
import io.github.hirannor.hexadocs.application.document.port.extraction.TextExtractor;
import io.github.hirannor.hexadocs.application.document.port.storage.document.DocumentStorage;
import io.github.hirannor.hexadocs.application.document.port.storage.documenttext.DocumentTextStorage;
import io.github.hirannor.hexadocs.application.document.service.FailureMessages;
import io.github.hirannor.hexadocs.application.document.usecase.DocumentTextExtracting;
import io.github.hirannor.hexadocs.application.document.usecase.ExtractDocumentText;
import io.github.hirannor.hexadocs.domain.document.Document;
import io.github.hirannor.hexadocs.domain.document.DocumentMetadataRepository;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJob;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobRepository;
import io.github.hirannor.hexadocs.infrastructure.messaging.MessagePublisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;

/**
 * Extracts the text of a document with the {@link TextExtractor} registered for its media type; a media type without
 * one fails the stage. Loading the file, parsing and OCR run without a database transaction. Only
 * the result is written, in one short transaction: the page texts, the job's text-extraction progress and the
 * {@link DocumentTextExtracted} event commit or roll back together. The job is loaded with its row lock
 * ({@link IngestionJobRepository#findByIdForUpdate}) and changed only through its domain transition, so a concurrent
 * stall recovery cannot be overwritten. A failure event is published only after that transaction has rolled back, in
 * a transaction of its own.
 */
@Service
class DocumentTextExtractionService implements DocumentTextExtracting {
    private static final Logger LOGGER = LoggerFactory.getLogger(DocumentTextExtractionService.class);

    private final DocumentMetadataRepository documents;
    private final DocumentStorage storage;
    private final TextExtractorSelection extractors;
    private final DocumentTextStorage documentTextStorage;
    private final MessagePublisher messages;
    private final IngestionJobRepository ingestionJobs;
    private final TransactionOperations transactions;

    DocumentTextExtractionService(final DocumentMetadataRepository documents, final DocumentStorage storage,
                                  final TextExtractorSelection extractors,
                                  final MessagePublisher messages, final DocumentTextStorage documentTextStorage,
                                  final IngestionJobRepository ingestionJobs,
                                  final PlatformTransactionManager transactionManager) {
        this.documents = documents;
        this.storage = storage;
        this.extractors = extractors;
        this.messages = messages;
        this.documentTextStorage = documentTextStorage;
        this.ingestionJobs = ingestionJobs;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    @Override
    public void extract(final ExtractDocumentText command) {
        try {
            LOGGER.info(
                    "Starting document text extraction | " + "documentId={} | ingestionJobId={} | " + "knowledgeBaseId={}",
                    command.documentId(), command.ingestionJobId(), command.knowledgeBaseId());

            final Document document = documents.findById(command.documentId())
                    .orElseThrow(() -> new IllegalStateException("Document not found: " + command.documentId()));

            final TextExtractor extractor = extractors.forMediaType(document.mediaType());

            final byte[] file = storage.loadById(command.documentId(), document.mediaType())
                    .orElseThrow(() -> new IllegalStateException("Document not found: " + command.documentId()));

            LOGGER.info("Document loaded from storage | " + "documentId={} | sizeBytes={}", command.documentId(),
                    file.length);

            LOGGER.info("Extracting text from document | documentId={} | mediaType={} | extractor={}",
                    command.documentId(), document.mediaType().value(), extractor.getClass().getSimpleName());

            final List<ExtractedPage> pages = extractor.extract(file);

            LOGGER.info("Text extraction completed | documentId={} | " + "pageCount={}", command.documentId(),
                    pages.size());

            if (pages.isEmpty()) {
                LOGGER.info("No pages extracted | documentId={}", command.documentId());

                throw new IllegalStateException("No pages extracted");
            }

            final int totalCharacters = pages.stream().mapToInt(page -> page.text().length()).sum();

            if (totalCharacters == 0) {
                LOGGER.info("Extracted text is empty | documentId={}", command.documentId());

                throw new IllegalStateException("Empty extracted text");
            }

            LOGGER.info("Saving extracted pages | documentId={} | " + "pageCount={} | totalCharacters={}",
                    command.documentId(), pages.size(), totalCharacters);

            transactions.executeWithoutResult(status -> {
                documentTextStorage.save(command.documentId(), pages);

                final IngestionJob job = ingestionJobs.findByIdForUpdate(command.ingestionJobId())
                        .orElseThrow(() -> new IllegalStateException("Job not found: " + command.ingestionJobId()));

                if (job.markTextExtracted()) {
                    ingestionJobs.save(job);

                    LOGGER.info("Ingestion job text extraction recorded | jobId={}",
                            command.ingestionJobId().asText());
                }

                LOGGER.info("Publishing DocumentTextExtracted event | " + "documentId={} | ingestionJobId={}",
                        command.documentId(), command.ingestionJobId());

                messages.publish(DocumentTextExtracted.record(command.ingestionJobId(), command.documentId(),
                        command.knowledgeBaseId()));
            });

            LOGGER.info("Document text extraction completed successfully | " + "documentId={}", command.documentId());

        } catch (final Exception e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }

            LOGGER.error("Document text extraction failed | ingestionJobId={} | documentId={}",
                    command.ingestionJobId(), command.documentId(), e);

            messages.publish(DocumentTextExtractionFailed.record(command.ingestionJobId(), FailureMessages.of(e)));
        }
    }
}
