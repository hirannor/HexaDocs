package io.github.hirannor.hexadocs.application.receipt.service;

import io.github.hirannor.hexadocs.application.document.port.extraction.ExtractedPage;
import io.github.hirannor.hexadocs.application.document.port.storage.document.DocumentStorage;
import io.github.hirannor.hexadocs.application.document.port.storage.documenttext.DocumentTextStorage;
import io.github.hirannor.hexadocs.application.receipt.port.extraction.ExtractedReceipt;
import io.github.hirannor.hexadocs.application.receipt.port.extraction.ReceiptExtractor;
import io.github.hirannor.hexadocs.application.receipt.service.ReceiptProductResolver.ProductResolution;
import io.github.hirannor.hexadocs.application.receipt.usecase.ExtractReceipt;
import io.github.hirannor.hexadocs.application.receipt.usecase.ReceiptExtracting;
import io.github.hirannor.hexadocs.domain.document.Document;
import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.document.DocumentMetadataRepository;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJob;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobRepository;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseNotFound;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseRepository;
import io.github.hirannor.hexadocs.domain.receipt.ContentFingerprint;
import io.github.hirannor.hexadocs.domain.receipt.CreateReceipt;
import io.github.hirannor.hexadocs.domain.receipt.Receipt;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptDuplicateDetector;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptDuplicateStatus;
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
 *     {@link ReceiptExtracted} again with the stored receipt's duplicate status, so the pipeline continues from the
 *     stored receipt and a re-run makes the same indexing decision.</li>
 * </ul>
 * Any failure publishes {@link ReceiptExtractionFailed} after the transaction has rolled back.
 * <p>
 * The new receipt is validated with the domain's {@link ReceiptValidator} before it is stored, in memory and outside
 * any transaction, so its validation status and findings are stored with it. Findings never fail the stage: a
 * receipt that needs review is stored, the job continues, and {@link ReceiptExtracted} is published as for any other.
 * <p>
 * Duplicates: before the model call, the stored file is read without a transaction and its
 * {@link ContentFingerprint} is computed. In the result transaction, after the job row is locked and its progress
 * recorded, the knowledge base row is locked ({@link KnowledgeBaseRepository#findByIdForUpdate}), then the earlier
 * receipts of the knowledge base with the same fingerprint or purchase date are loaded and the domain's
 * {@link ReceiptDuplicateDetector} records whether the receipt is a confirmed or suspected duplicate. The knowledge
 * base lock serializes the result transactions of receipts in the same knowledge base, so each one sees every receipt
 * committed before it, even with concurrent consumers; receipts of other knowledge bases don't wait for each other.
 * The lock order is always job, then knowledge base. The status is stored with the receipt and carried by
 * {@link ReceiptExtracted}. A duplicate is kept and never fails the stage; the next stage keeps a confirmed duplicate
 * out of chat retrieval.
 * <p>
 * Products: after validation and outside any transaction, {@link ReceiptProductResolver} looks up the stored product
 * mappings of the printed item names and calls the product normalizer for the unknown ones only. In the result
 * transaction, after the duplicate check, the new mappings are stored and every line item gets its normalized product
 * and category, so the mappings and the receipt commit or roll back together. A normalizer failure fails the stage
 * like any other.
 */
@Service
class ReceiptExtractionService implements ReceiptExtracting {

    private static final Logger LOGGER = LoggerFactory.getLogger(ReceiptExtractionService.class);

    private static final String PAGE_SEPARATOR = "\n\n";

    private final DocumentMetadataRepository documents;
    private final DocumentStorage documentStorage;
    private final DocumentTextStorage documentTexts;
    private final ReceiptExtractor extractor;
    private final ReceiptRepository receipts;
    private final IngestionJobRepository ingestionJobs;
    private final KnowledgeBaseRepository knowledgeBases;
    private final MessagePublisher messages;
    private final ReceiptValidator validator;
    private final ReceiptDuplicateDetector duplicateDetector;
    private final ReceiptProductResolver productResolver;
    private final TransactionOperations transactions;

    ReceiptExtractionService(final DocumentMetadataRepository documents, final DocumentStorage documentStorage,
                             final DocumentTextStorage documentTexts, final ReceiptExtractor extractor,
                             final ReceiptRepository receipts, final IngestionJobRepository ingestionJobs,
                             final KnowledgeBaseRepository knowledgeBases, final MessagePublisher messages,
                             final ReceiptValidator validator, final ReceiptProductResolver productResolver,
                             final PlatformTransactionManager transactionManager) {
        this.documents = documents;
        this.documentStorage = documentStorage;
        this.documentTexts = documentTexts;
        this.extractor = extractor;
        this.receipts = receipts;
        this.ingestionJobs = ingestionJobs;
        this.knowledgeBases = knowledgeBases;
        this.messages = messages;
        this.validator = validator;
        this.duplicateDetector = new ReceiptDuplicateDetector();
        this.productResolver = productResolver;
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
                final ReceiptDuplicateStatus duplicateStatus = receipts.findByDocumentId(command.documentId())
                        .map(Receipt::duplicateStatus)
                        .orElseThrow(() -> new IllegalStateException("Stored receipt not found for documentId: "
                                + command.documentId().asText()));

                LOGGER.info("Receipt already stored, continuing without extraction | documentId={} | "
                                + "ingestionJobId={} | duplicateStatus={}", command.documentId().asText(),
                        command.ingestionJobId().asText(), duplicateStatus);

                messages.publish(ReceiptExtracted.record(command.ingestionJobId(), command.documentId(),
                        command.knowledgeBaseId(), duplicateStatus));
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

            final ContentFingerprint fingerprint = fingerprintOf(command.documentId());

            final ExtractedReceipt extracted = extractor.extract(text);

            final Receipt receipt = Receipt.create(CreateReceipt.issue(command.documentId(),
                    command.knowledgeBaseId(), fingerprint, extracted.merchantName(), extracted.purchaseDate(),
                    extracted.purchaseTime(), extracted.currency(), extracted.lineItems(), extracted.adjustments(),
                    extracted.taxes(), extracted.total()));

            LOGGER.info("Receipt extracted | documentId={} | lineItems={} | adjustments={} | taxes={} | "
                            + "totalPrinted={}", command.documentId().asText(), receipt.lineItems().size(),
                    receipt.adjustments().size(), receipt.taxes().size(), receipt.total() != null);

            receipt.validate(validator);

            LOGGER.info("Receipt validated | documentId={} | status={} | findings={}",
                    command.documentId().asText(), receipt.validationStatus(),
                    receipt.validationFindings().stream().map(finding -> finding.code().name()).toList());

            final ProductResolution products = productResolver.resolve(receipt.merchantName(), receipt.lineItems());

            final boolean applied = Boolean.TRUE.equals(transactions.execute(status -> {
                final IngestionJob job = ingestionJobs.findByIdForUpdate(command.ingestionJobId())
                        .orElseThrow(() -> new IllegalStateException("Job not found: " + command.ingestionJobId()));

                if (!job.markStructuredDataStored()) {
                    return false;
                }

                knowledgeBases.findByIdForUpdate(receipt.knowledgeBaseId())
                        .orElseThrow(() -> new KnowledgeBaseNotFound("Knowledge base not found: "
                                + receipt.knowledgeBaseId().asText()));

                receipt.checkDuplicates(duplicateDetector, receipts.findDuplicateCandidates(
                        receipt.knowledgeBaseId(), receipt.contentFingerprint(), receipt.purchaseDate()));

                receipt.normalizeProducts(productResolver.store(products));

                ingestionJobs.save(job);
                receipts.save(receipt);

                messages.publish(ReceiptExtracted.record(command.ingestionJobId(), command.documentId(),
                        command.knowledgeBaseId(), receipt.duplicateStatus()));

                return true;
            }));

            if (!applied) {
                LOGGER.info("Late or duplicate receipt extraction result discarded | documentId={} | "
                        + "ingestionJobId={}", command.documentId().asText(), command.ingestionJobId().asText());
                return;
            }

            LOGGER.info("Receipt stored | documentId={} | receiptId={} | duplicateStatus={} | duplicateOf={}",
                    command.documentId().asText(), receipt.id().asText(), receipt.duplicateStatus(),
                    receipt.duplicateOf() == null ? null : receipt.duplicateOf().asText());

        } catch (final Exception e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }

            LOGGER.error("Receipt extraction failed | ingestionJobId={} | documentId={}",
                    command.ingestionJobId().asText(), command.documentId().asText(), e);

            messages.publish(ReceiptExtractionFailed.record(command.ingestionJobId(), failureMessage(e)));
        }
    }

    /**
     * Reads the document's stored file and fingerprints its bytes. Runs outside any transaction.
     */
    private ContentFingerprint fingerprintOf(final DocumentId documentId) {
        final Document document = documents.findById(documentId)
                .orElseThrow(() -> new IllegalStateException("Document not found: " + documentId.asText()));

        final byte[] content = documentStorage.loadById(documentId, document.mediaType())
                .orElseThrow(() -> new IllegalStateException("Stored file not found for documentId: "
                        + documentId.asText()));

        return ContentFingerprint.of(content);
    }

    private static String failureMessage(final Exception failure) {
        final String message = failure.getMessage();

        return message == null || message.isBlank() ? failure.getClass().getName() : message;
    }
}
