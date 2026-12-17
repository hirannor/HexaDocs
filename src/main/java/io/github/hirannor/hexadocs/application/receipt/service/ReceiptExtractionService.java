package io.github.hirannor.hexadocs.application.receipt.service;

import io.github.hirannor.hexadocs.application.document.port.extraction.ExtractedPage;
import io.github.hirannor.hexadocs.application.document.port.storage.documenttext.DocumentTextStorage;
import io.github.hirannor.hexadocs.application.receipt.port.extraction.ExtractedReceipt;
import io.github.hirannor.hexadocs.application.receipt.port.extraction.ReceiptExtractor;
import io.github.hirannor.hexadocs.application.receipt.usecase.ExtractReceipt;
import io.github.hirannor.hexadocs.application.receipt.usecase.ReceiptExtracting;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJob;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobRepository;
import io.github.hirannor.hexadocs.domain.receipt.CreateReceipt;
import io.github.hirannor.hexadocs.domain.receipt.Receipt;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptRepository;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptValidator;
import io.github.hirannor.hexadocs.infrastructure.messaging.MessagePublisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.stream.Collectors;

/**
 * Extracts a receipt's printed values with the {@link ReceiptExtractor} and stores them as a {@link Receipt}. Reading
 * the extracted text and the extractor call run without a database transaction. The result is stored in one short
 * transaction that first loads the ingestion job with its row lock ({@link IngestionJobRepository#findByIdForUpdate})
 * and records the progress through the job's own transition ({@link IngestionJob#markStructuredDataStored()}):
 * <ul>
 *     <li>If the job is finished or its structured data is already stored, the result is late or a duplicate. It is
 *     discarded and nothing is published.</li>
 *     <li>Otherwise the receipt, the job's progress and the {@link ReceiptExtracted} event commit or roll back
 *     together.</li>
 * </ul>
 * Before extracting, the job is read without a lock:
 * <ul>
 *     <li>A finished job is skipped without a model call or an event.</li>
 *     <li>A job whose structured data is already stored (redelivery, stall recovery) skips the extractor and publishes
 *     {@link ReceiptExtracted} again, so the pipeline continues from the stored receipt.</li>
 * </ul>
 * Any failure publishes {@link ReceiptExtractionFailed} after the transaction has rolled back.
 * <p>
 * The new receipt is validated with the domain's {@link ReceiptValidator} before it is stored, in memory and outside
 * any transaction, so its validation status and findings are stored with it. Findings never fail the stage: a
 * receipt that needs review is stored, the job continues, and {@link ReceiptExtracted} is published as for any other.
 */
@Service
class ReceiptExtractionService implements ReceiptExtracting {

    private static final Logger LOGGER = LoggerFactory.getLogger(ReceiptExtractionService.class);

    private static final String PAGE_SEPARATOR = "\n\n";

    private final DocumentTextStorage documentTexts;
    private final ReceiptExtractor extractor;
    private final ReceiptRepository receipts;
    private final IngestionJobRepository ingestionJobs;
    private final MessagePublisher messages;
    private final ReceiptValidator validator;
    private final TransactionOperations transactions;

    ReceiptExtractionService(final DocumentTextStorage documentTexts, final ReceiptExtractor extractor,
                             final ReceiptRepository receipts, final IngestionJobRepository ingestionJobs,
                             final MessagePublisher messages, final ReceiptValidator validator,
                             final PlatformTransactionManager transactionManager) {
        this.documentTexts = documentTexts;
        this.extractor = extractor;
        this.receipts = receipts;
        this.ingestionJobs = ingestionJobs;
        this.messages = messages;
        this.validator = validator;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    @Override
    public void extract(final ExtractReceipt command) {
        try {
            final IngestionJob current = ingestionJobs.findById(command.ingestionJobId())
                    .orElseThrow(() -> new IllegalStateException("Job not found: " + command.ingestionJobId()));

            if (current.isFinished()) {
                LOGGER.info("Ingestion job already finished, receipt extraction skipped | documentId={} | "
                                + "ingestionJobId={} | status={}", command.documentId().asText(),
                        command.ingestionJobId().asText(), current.status());
                return;
            }

            if (current.structuredDataStored()) {
                LOGGER.info("Receipt already stored, continuing without extraction | documentId={} | "
                        + "ingestionJobId={}", command.documentId().asText(), command.ingestionJobId().asText());

                messages.publish(ReceiptExtracted.record(command.ingestionJobId(), command.documentId(),
                        command.knowledgeBaseId()));
                return;
            }

            LOGGER.info("Starting receipt extraction | documentId={} | ingestionJobId={}",
                    command.documentId().asText(), command.ingestionJobId().asText());

            final String text = documentTexts.load(command.documentId()).stream()
                    .map(ExtractedPage::text)
                    .collect(Collectors.joining(PAGE_SEPARATOR));

            if (text.isBlank()) {
                throw new IllegalStateException("Extracted text not found for documentId: " + command.documentId());
            }

            final ExtractedReceipt extracted = extractor.extract(text);

            final Receipt receipt = Receipt.create(CreateReceipt.issue(command.documentId(),
                    command.knowledgeBaseId(), extracted.merchantName(), extracted.purchaseDate(),
                    extracted.purchaseTime(), extracted.currency(), extracted.lineItems(), extracted.adjustments(),
                    extracted.taxes(), extracted.total()));

            LOGGER.info("Receipt extracted | documentId={} | lineItems={} | adjustments={} | taxes={} | "
                            + "totalPrinted={}", command.documentId().asText(), receipt.lineItems().size(),
                    receipt.adjustments().size(), receipt.taxes().size(), receipt.total() != null);

            receipt.validate(validator);

            LOGGER.info("Receipt validated | documentId={} | status={} | findings={}",
                    command.documentId().asText(), receipt.validationStatus(),
                    receipt.validationFindings().stream().map(finding -> finding.code().name()).toList());

            final boolean applied = Boolean.TRUE.equals(transactions.execute(status -> {
                final IngestionJob job = ingestionJobs.findByIdForUpdate(command.ingestionJobId())
                        .orElseThrow(() -> new IllegalStateException("Job not found: " + command.ingestionJobId()));

                if (!job.markStructuredDataStored()) {
                    return false;
                }

                ingestionJobs.save(job);
                receipts.save(receipt);

                messages.publish(ReceiptExtracted.record(command.ingestionJobId(), command.documentId(),
                        command.knowledgeBaseId()));

                return true;
            }));

            if (!applied) {
                LOGGER.info("Late or duplicate receipt extraction result discarded | documentId={} | "
                        + "ingestionJobId={}", command.documentId().asText(), command.ingestionJobId().asText());
                return;
            }

            LOGGER.info("Receipt stored | documentId={} | receiptId={}", command.documentId().asText(),
                    receipt.id().asText());

        } catch (final Exception e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }

            LOGGER.error("Receipt extraction failed | ingestionJobId={} | documentId={}",
                    command.ingestionJobId().asText(), command.documentId().asText(), e);

            messages.publish(ReceiptExtractionFailed.record(command.ingestionJobId(), failureMessage(e)));
        }
    }

    private static String failureMessage(final Exception failure) {
        final String message = failure.getMessage();

        return message == null || message.isBlank() ? failure.getClass().getName() : message;
    }
}
