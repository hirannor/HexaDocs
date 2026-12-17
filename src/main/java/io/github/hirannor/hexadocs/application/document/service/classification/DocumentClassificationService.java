package io.github.hirannor.hexadocs.application.document.service.classification;

import io.github.hirannor.hexadocs.application.document.port.classification.DocumentClassifier;
import io.github.hirannor.hexadocs.application.document.port.extraction.ExtractedPage;
import io.github.hirannor.hexadocs.application.document.port.storage.documenttext.DocumentTextStorage;
import io.github.hirannor.hexadocs.application.document.service.FailureMessages;
import io.github.hirannor.hexadocs.application.document.usecase.ClassifyDocument;
import io.github.hirannor.hexadocs.application.document.usecase.DocumentClassifying;
import io.github.hirannor.hexadocs.domain.document.Document;
import io.github.hirannor.hexadocs.domain.document.DocumentMetadataRepository;
import io.github.hirannor.hexadocs.domain.document.DocumentType;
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
import java.util.stream.Collectors;

/**
 * Classifies a document by its extracted text with the {@link DocumentClassifier}. Loading the text and the classifier
 * call run without a database transaction. The result is applied in one short transaction that first locks the
 * ingestion job and rechecks it:
 * <ul>
 *     <li>If the job is finished or its classification is already recorded, the result is late or a duplicate. It is
 *     discarded, so it never overwrites a committed classification, and nothing is published.</li>
 *     <li>Otherwise the document type, the job's classification progress and the {@link DocumentClassified} event
 *     commit or roll back together.</li>
 * </ul>
 * Invalid or uncertain classifier output is already {@link DocumentType#GENERAL}. Any failure, including a classifier
 * that cannot be reached, publishes {@link DocumentClassificationFailed} after the transaction has rolled back.
 */
@Service
class DocumentClassificationService implements DocumentClassifying {
    private static final Logger LOGGER = LoggerFactory.getLogger(DocumentClassificationService.class);

    private static final String PAGE_SEPARATOR = "\n\n";

    private final DocumentMetadataRepository documents;
    private final DocumentTextStorage documentTextStorage;
    private final DocumentClassifier classifier;
    private final IngestionJobRepository ingestionJobs;
    private final MessagePublisher messages;
    private final TransactionOperations transactions;

    DocumentClassificationService(final DocumentMetadataRepository documents,
                                  final DocumentTextStorage documentTextStorage, final DocumentClassifier classifier,
                                  final IngestionJobRepository ingestionJobs,
                                  final MessagePublisher messages,
                                  final PlatformTransactionManager transactionManager) {
        this.documents = documents;
        this.documentTextStorage = documentTextStorage;
        this.classifier = classifier;
        this.ingestionJobs = ingestionJobs;
        this.messages = messages;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    @Override
    public void classify(final ClassifyDocument command) {
        try {
            LOGGER.info("Starting document classification | documentId={} | ingestionJobId={}",
                    command.documentId().asText(), command.ingestionJobId().asText());

            final Document document = documents.findById(command.documentId())
                    .orElseThrow(() -> new IllegalStateException("Document not found: " + command.documentId()));

            final List<ExtractedPage> pages = documentTextStorage.load(command.documentId());

            final String text = pages.stream().map(ExtractedPage::text)
                    .filter(pageText -> pageText != null && !pageText.isBlank())
                    .collect(Collectors.joining(PAGE_SEPARATOR));

            if (text.isBlank()) {
                throw new IllegalStateException("Extracted text not found for documentId: " + command.documentId());
            }

            final DocumentType documentType = classifier.classify(text);

            LOGGER.info("Document classified | documentId={} | documentType={} | textCharacters={}",
                    command.documentId().asText(), documentType, text.length());

            final boolean applied = Boolean.TRUE.equals(transactions.execute(status -> {
                final IngestionJob job = ingestionJobs.findByIdForUpdate(command.ingestionJobId())
                        .orElseThrow(() -> new IllegalStateException("Job not found: " + command.ingestionJobId()));

                if (!job.markDocumentClassified()) {
                    return false;
                }

                ingestionJobs.save(job);

                document.classifyAs(documentType);
                documents.save(document);

                messages.publish(DocumentClassified.record(command.ingestionJobId(), command.documentId(),
                        command.knowledgeBaseId()));

                return true;
            }));

            if (!applied) {
                LOGGER.info("Late or duplicate classification result discarded | documentId={} | ingestionJobId={} "
                                + "| documentType={}", command.documentId().asText(),
                        command.ingestionJobId().asText(), documentType);
                return;
            }

            LOGGER.info("Document classification completed successfully | documentId={} | documentType={}",
                    command.documentId().asText(), documentType);

        } catch (final Exception e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }

            LOGGER.error("Document classification failed | ingestionJobId={} | documentId={}",
                    command.ingestionJobId().asText(), command.documentId().asText(), e);

            messages.publish(DocumentClassificationFailed.record(command.ingestionJobId(), FailureMessages.of(e)));
        }
    }
}
