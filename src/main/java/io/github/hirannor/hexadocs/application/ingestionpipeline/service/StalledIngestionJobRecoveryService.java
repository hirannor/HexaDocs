package io.github.hirannor.hexadocs.application.ingestionpipeline.service;

import io.github.hirannor.hexadocs.application.document.service.classification.DocumentClassified;
import io.github.hirannor.hexadocs.application.document.service.extraction.DocumentTextExtracted;
import io.github.hirannor.hexadocs.application.ingestionpipeline.usecase.StalledIngestionJobRecovering;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJob;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobRepository;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobStarted;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionStage;
import io.github.hirannor.hexadocs.infrastructure.messaging.MessagePublisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Re-drives or fails stalled ingestion jobs.
 * <ul>
 *     <li>One batch runs in one transaction. The claimed jobs stay locked until it ends, and the pipeline's own state
 *     changes wait for that lock, so neither side overwrites the other. Jobs the pipeline has locked are skipped
 *     until the next run.</li>
 *     <li>A job's recovery attempt, its state change and the re-drive event (stored in the transactional outbox by
 *     {@link MessagePublisher}) commit or roll back together.</li>
 *     <li>A re-drive re-publishes the existing input event of the job's current stage. The idempotent pipeline
 *     handlers skip it, or a late original event, once the stage has succeeded or the job has finished.</li>
 *     <li>A job is re-driven at most {@code maxAttempts} times over its lifetime, then failed, so recovery produces at
 *     most that many events per job. The only exception is a job that was never started: it cannot be failed, so it
 *     is started even at the limit.</li>
 * </ul>
 * A job is failed through the domain transition rather than {@code IngestionJobFailing}: that use case runs in a
 * transaction of its own and would wait for the lock this transaction already holds.
 */
@Service
class StalledIngestionJobRecoveryService implements StalledIngestionJobRecovering {

    static final int BATCH_SIZE = 50;

    private static final Logger LOGGER = LoggerFactory.getLogger(StalledIngestionJobRecoveryService.class);

    private final IngestionJobRepository ingestionJobs;
    private final MessagePublisher messages;
    private final Duration stallThreshold;
    private final int maxAttempts;

    StalledIngestionJobRecoveryService(final IngestionJobRepository ingestionJobs, final MessagePublisher messages,
                                       final IngestionRecoveryProperties properties) {
        this.ingestionJobs = ingestionJobs;
        this.messages = messages;
        this.stallThreshold = properties.stallThreshold();
        this.maxAttempts = properties.maxAttempts();
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recoverStalled() {
        final Instant cutoff = Instant.now().minus(stallThreshold);

        final List<IngestionJob> stalled = ingestionJobs.findStalledForUpdate(cutoff, BATCH_SIZE);

        for (final IngestionJob job : stalled) {
            if (job.isStalled(cutoff)) {
                recover(job);
            }
        }
    }

    private void recover(final IngestionJob job) {
        final IngestionStage stage = job.currentStage();

        // A job that was never started cannot be failed; starting it is always possible and makes it failable later.
        if (job.recoveryAttempts() >= maxAttempts && stage != IngestionStage.JOB_START) {
            failStalled(job, stage);
            return;
        }

        job.recordRecoveryAttempt();

        if (stage == IngestionStage.JOB_START) {
            job.start();
        }

        ingestionJobs.save(job);

        job.events().forEach(messages::publish);
        job.clearEvents();

        switch (stage) {
            case JOB_START -> {
                // start() raised IngestionJobStarted, published above.
            }
            case TEXT_EXTRACTION ->
                    messages.publish(IngestionJobStarted.record(job.id(), job.documentId(), job.knowledgeBaseId()));
            case DOCUMENT_CLASSIFICATION ->
                    messages.publish(DocumentTextExtracted.record(job.id(), job.documentId(), job.knowledgeBaseId()));
            case VECTOR_INDEXING ->
                    messages.publish(DocumentClassified.record(job.id(), job.documentId(), job.knowledgeBaseId()));
        }

        LOGGER.warn("Stalled ingestion job re-driven | ingestionJobId={} | documentId={} | stage={} | "
                        + "recoveryAttempt={} | maxAttempts={}", job.id().asText(), job.documentId().asText(), stage,
                job.recoveryAttempts(), maxAttempts);
    }

    private void failStalled(final IngestionJob job, final IngestionStage stage) {
        final String error = "Ingestion stalled at stage " + stage + " after " + job.recoveryAttempts()
                + " recovery attempts";

        job.fail(error);

        ingestionJobs.save(job);

        job.events().forEach(messages::publish);
        job.clearEvents();

        LOGGER.error("Stalled ingestion job failed | ingestionJobId={} | documentId={} | stage={} | "
                        + "recoveryAttempts={} | error={}", job.id().asText(), job.documentId().asText(), stage,
                job.recoveryAttempts(), error);
    }
}
