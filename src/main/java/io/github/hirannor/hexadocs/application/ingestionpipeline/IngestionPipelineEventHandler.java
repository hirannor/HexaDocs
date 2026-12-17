package io.github.hirannor.hexadocs.application.ingestionpipeline;


import io.github.hirannor.hexadocs.application.document.service.classification.DocumentClassificationFailed;
import io.github.hirannor.hexadocs.application.document.service.classification.DocumentClassified;
import io.github.hirannor.hexadocs.application.document.service.extraction.DocumentTextExtracted;
import io.github.hirannor.hexadocs.application.document.service.extraction.DocumentTextExtractionFailed;
import io.github.hirannor.hexadocs.application.document.service.indexing.DocumentVectorIndexingFailed;
import io.github.hirannor.hexadocs.application.document.service.processing.DocumentProcessingFailed;
import io.github.hirannor.hexadocs.application.document.usecase.*;
import io.github.hirannor.hexadocs.application.ingestionjob.usecase.FailIngestionJob;
import io.github.hirannor.hexadocs.application.ingestionjob.usecase.IngestionJobCompleting;
import io.github.hirannor.hexadocs.application.ingestionjob.usecase.IngestionJobDisplaying;
import io.github.hirannor.hexadocs.application.ingestionjob.usecase.IngestionJobFailing;
import io.github.hirannor.hexadocs.application.ingestionjob.usecase.IngestionJobStarting;
import io.github.hirannor.hexadocs.domain.document.events.DocumentRegistered;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJob;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobAlreadyExists;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobId;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobStarted;
import io.github.hirannor.hexadocs.domain.ingestionjob.JobStatus;
import io.github.hirannor.hexadocs.domain.ingestionjob.StartIngestionJob;
import io.github.hirannor.hexadocs.infrastructure.messaging.Message;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.function.Predicate;

/**
 * Orchestrates the ingestion pipeline: job start, text extraction, document classification, then processing by
 * document type ({@link DocumentProcessing}), which currently ends in vector indexing for every type. Every event may
 * be delivered more than once, so each handler is idempotent:
 * <ul>
 *     <li>A document gets at most one ingestion job (also enforced by a database constraint).</li>
 *     <li>Every event for a finished (COMPLETED or FAILED) job is skipped, so a finished job is never re-run or
 *     changed.</li>
 *     <li>Text extraction records its success on the job in the same transaction that stores the page texts and the
 *     {@link DocumentTextExtracted} outbox row. After that, a duplicate {@link IngestionJobStarted} is not re-run and
 *     a {@link DocumentTextExtractionFailed} from a duplicate run cannot fail the job.</li>
 *     <li>Document classification does the same with the document type and {@link DocumentClassified}. After that, a
 *     duplicate {@link DocumentTextExtracted} is not re-run and a {@link DocumentClassificationFailed} from a
 *     duplicate run cannot fail the job. With the single, ordered queue consumer, the successful run's
 *     {@link DocumentVectorIndexed} is always handled before a failure from a later duplicate processing or indexing
 *     run.</li>
 *     <li>{@link DocumentClassified} has no progress flag of its own: a redelivered or re-driven one re-runs
 *     processing, which reads the document type from the document, so it takes the same branch and its indexing
 *     replaces the document's vectors instead of appending.</li>
 *     <li>Events for a job that cannot be found are processed. Ingestion events are relayed through the outbox only
 *     after the producing transaction has committed, so this is a safe default rather than an expected case.</li>
 * </ul>
 */
@Component
public class IngestionPipelineEventHandler {

    private static final Logger LOGGER = LoggerFactory.getLogger(IngestionPipelineEventHandler.class);

    private final IngestionJobStarting ingestionJob;
    private final IngestionJobCompleting ingestionJobCompleting;
    private final IngestionJobFailing ingestionJobFailing;
    private final IngestionJobDisplaying ingestionJobDisplaying;
    private final DocumentProcessing documentProcessing;
    private final DocumentTextExtracting document;
    private final DocumentClassifying documentClassifying;

    public IngestionPipelineEventHandler(final IngestionJobStarting ingestionJob,
                                         final IngestionJobCompleting ingestionJobCompleting,
                                         final IngestionJobFailing ingestionJobFailing,
                                         final IngestionJobDisplaying ingestionJobDisplaying,
                                         final DocumentProcessing documentProcessing,
                                         final DocumentTextExtracting document,
                                         final DocumentClassifying documentClassifying) {
        this.ingestionJob = ingestionJob;
        this.ingestionJobCompleting = ingestionJobCompleting;
        this.ingestionJobFailing = ingestionJobFailing;
        this.ingestionJobDisplaying = ingestionJobDisplaying;
        this.documentProcessing = documentProcessing;
        this.document = document;
        this.documentClassifying = documentClassifying;
    }

    @EventListener
    void handle(final DocumentRegistered event) {
        try {
            ingestionJob.start(StartIngestionJob.issue(event.documentId(), event.knowledgeBaseId()));
        } catch (final IngestionJobAlreadyExists e) {
            logSkipped(event, e.ingestionJobId(), e.status());
        }
    }

    @EventListener
    void handle(final IngestionJobStarted event) {
        if (isSkipped(event, event.jobId(), job -> job.isFinished() || job.textExtracted())) {
            return;
        }

        document.extract(ExtractDocumentText.issue(event.jobId(), event.documentId(), event.knowledgeBaseId()));
    }

    @EventListener
    void handle(final DocumentTextExtracted event) {
        if (isSkipped(event, event.ingestionJobId(), job -> job.isFinished() || job.documentClassified())) {
            return;
        }

        documentClassifying.classify(
                ClassifyDocument.issue(event.ingestionJobId(), event.document(), event.knowledgeBaseId()));
    }

    @EventListener
    void handle(final DocumentClassified event) {
        if (isSkipped(event, event.ingestionJobId(), IngestionJob::isFinished)) {
            return;
        }

        documentProcessing.process(
                ProcessDocument.issue(event.ingestionJobId(), event.knowledgeBaseId(), event.documentId()));
    }

    @EventListener
    void handle(final DocumentProcessingFailed event) {
        if (isSkipped(event, event.ingestionJobId(), IngestionJob::isFinished)) {
            return;
        }

        ingestionJobFailing.fail(FailIngestionJob.issue(event.ingestionJobId(), event.error()));
    }

    @EventListener
    void handle(final DocumentVectorIndexed event) {
        if (isSkipped(event, event.ingestionJobId(), IngestionJob::isFinished)) {
            return;
        }

        ingestionJobCompleting.complete(event.ingestionJobId());
    }

    @EventListener
    void handle(final DocumentVectorIndexingFailed event) {
        if (isSkipped(event, event.ingestionJobId(), IngestionJob::isFinished)) {
            return;
        }

        ingestionJobFailing.fail(FailIngestionJob.issue(event.ingestionJobId(), event.error()));
    }

    @EventListener
    void handle(final DocumentClassificationFailed event) {
        if (isSkipped(event, event.ingestionJobId(), job -> job.isFinished() || job.documentClassified())) {
            return;
        }

        ingestionJobFailing.fail(FailIngestionJob.issue(event.ingestionJobId(), event.error()));
    }

    @EventListener
    void handle(final DocumentTextExtractionFailed event) {
        if (isSkipped(event, event.ingestionJobId(), job -> job.isFinished() || job.textExtracted())) {
            return;
        }

        ingestionJobFailing.fail(FailIngestionJob.issue(event.ingestionJobId(), event.error()));
    }

    private boolean isSkipped(final Message event, final IngestionJobId jobId, final Predicate<IngestionJob> skipWhen) {
        final Optional<IngestionJob> job = ingestionJobDisplaying.displayBy(jobId).filter(skipWhen);

        job.ifPresent(found -> logSkipped(event, found.id(), found.status()));

        return job.isPresent();
    }

    private void logSkipped(final Message event, final IngestionJobId jobId, final JobStatus status) {
        LOGGER.info("Skipping duplicate ingestion event | messageId={} | ingestionJobId={} | event={} | status={}",
                event.id().asText(), jobId.asText(), event.getClass().getSimpleName(), status);
    }
}
