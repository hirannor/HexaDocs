package io.github.hirannor.hexadocs.application.receipt.event;

import io.github.hirannor.hexadocs.application.document.service.processing.ReceiptProcessingRequested;
import io.github.hirannor.hexadocs.application.document.usecase.DocumentVectorIndexing;
import io.github.hirannor.hexadocs.application.document.usecase.IndexDocument;
import io.github.hirannor.hexadocs.application.ingestionjob.usecase.FailIngestionJob;
import io.github.hirannor.hexadocs.application.ingestionjob.usecase.IngestionJobCompleting;
import io.github.hirannor.hexadocs.application.ingestionjob.usecase.IngestionJobDisplaying;
import io.github.hirannor.hexadocs.application.ingestionjob.usecase.IngestionJobFailing;
import io.github.hirannor.hexadocs.application.receipt.service.ReceiptExtracted;
import io.github.hirannor.hexadocs.application.receipt.service.ReceiptExtractionFailed;
import io.github.hirannor.hexadocs.application.receipt.usecase.ExtractReceipt;
import io.github.hirannor.hexadocs.application.receipt.usecase.ReceiptExtracting;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJob;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobId;
import io.github.hirannor.hexadocs.infrastructure.messaging.Message;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.function.Predicate;

/**
 * Orchestrates the receipt branch of the ingestion pipeline, so the generic pipeline stays free of receipt-specific
 * logic, and the stage services use only repositories and ports, never another use case. Calls between contexts
 * happen here, through use cases.
 * <ul>
 *     <li>{@link ReceiptProcessingRequested}: the receipt's structured data is extracted ({@link ReceiptExtracting}).
 *     </li>
 *     <li>{@link ReceiptExtracted}: the receipt is indexed for chat through the existing RAG pipeline, whose
 *     {@code DocumentVectorIndexed} completes the job. A confirmed duplicate (the same file as an earlier receipt of
 *     the knowledge base) is not indexed, so its content is retrievable only once, and its job completes at once; so
 *     does every receipt's job with indexing disabled. Either way a job only completes after the receipt has been
 *     stored, because {@link ReceiptExtracted} commits with it.</li>
 *     <li>{@link ReceiptExtractionFailed}: the job fails with the extraction error.</li>
 * </ul>
 * Both events may be delivered more than once. Events for a finished job are skipped, and a failure is ignored once
 * the job's structured data is stored, so a duplicate run can never fail a job whose receipt was stored.
 */
@Component
class ReceiptIngestionEventHandler {

    private static final Logger LOGGER = LoggerFactory.getLogger(ReceiptIngestionEventHandler.class);

    private final IngestionJobDisplaying jobs;
    private final IngestionJobCompleting completion;
    private final IngestionJobFailing failure;
    private final DocumentVectorIndexing vectors;
    private final ReceiptExtracting receipts;
    private final boolean indexingEnabled;

    ReceiptIngestionEventHandler(final IngestionJobDisplaying jobs,
                                 final IngestionJobCompleting completion,
                                 final IngestionJobFailing failure,
                                 final DocumentVectorIndexing vectors,
                                 final ReceiptExtracting receipts,
                                 final ReceiptProcessingProperties properties) {
        this.jobs = jobs;
        this.completion = completion;
        this.failure = failure;
        this.vectors = vectors;
        this.receipts = receipts;
        this.indexingEnabled = properties.indexingEnabled();
    }

    @EventListener
    void handle(final ReceiptProcessingRequested event) {
        if (isSkipped(event, event.ingestionJobId(), IngestionJob::isFinished)) {
            return;
        }

        receipts.extract(
                ExtractReceipt.issue(event.ingestionJobId(), event.documentId(), event.knowledgeBaseId()));
    }

    @EventListener
    void handle(final ReceiptExtracted event) {
        if (isSkipped(event, event.ingestionJobId(), IngestionJob::isFinished)) {
            return;
        }

        if (event.confirmedDuplicate()) {
            LOGGER.info("Confirmed duplicate receipt, completing without vector indexing | documentId={} | "
                    + "ingestionJobId={}", event.documentId().asText(), event.ingestionJobId().asText());

            completion.complete(event.ingestionJobId());
            return;
        }

        if (indexingEnabled) {
            vectors.index(IndexDocument.issue(event.ingestionJobId(), event.knowledgeBaseId(), event.documentId()));
            return;
        }

        LOGGER.info("Receipt indexing disabled, completing without vector indexing | documentId={} | "
                + "ingestionJobId={}", event.documentId().asText(), event.ingestionJobId().asText());

        completion.complete(event.ingestionJobId());
    }

    @EventListener
    void handle(final ReceiptExtractionFailed event) {
        if (isSkipped(event, event.ingestionJobId(), job -> job.isFinished() || job.structuredDataStored())) {
            return;
        }

        failure.fail(FailIngestionJob.issue(event.ingestionJobId(), event.error()));
    }

    private boolean isSkipped(final Message event, final IngestionJobId jobId, final Predicate<IngestionJob> skipWhen) {
        final Optional<IngestionJob> job = jobs.displayBy(jobId).filter(skipWhen);

        job.ifPresent(found -> LOGGER.info("Skipping duplicate ingestion event | messageId={} | ingestionJobId={} | "
                        + "event={} | status={}", event.id().asText(), found.id().asText(),
                event.getClass().getSimpleName(), found.status()));

        return job.isPresent();
    }
}
