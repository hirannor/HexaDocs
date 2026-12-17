package io.github.hirannor.hexadocs.application.ingestionjob.service;

import io.github.hirannor.hexadocs.application.ingestionjob.usecase.FailIngestionJob;
import io.github.hirannor.hexadocs.application.ingestionjob.usecase.IngestionJobCompleting;
import io.github.hirannor.hexadocs.application.ingestionjob.usecase.IngestionJobDisplaying;
import io.github.hirannor.hexadocs.application.ingestionjob.usecase.IngestionJobFailing;
import io.github.hirannor.hexadocs.application.ingestionjob.usecase.IngestionJobProgressRecording;
import io.github.hirannor.hexadocs.application.ingestionjob.usecase.IngestionJobStarting;
import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJob;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobAlreadyExists;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobId;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobRepository;
import io.github.hirannor.hexadocs.domain.ingestionjob.StartIngestionJob;
import io.github.hirannor.hexadocs.infrastructure.messaging.MessagePublisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

/**
 * State changes load the job with a row lock ({@link IngestionJobRepository#findByIdForUpdate}), so they are decided
 * on the latest committed state. A concurrent stall recovery therefore cannot be overwritten with a stale state, and
 * a terminal state set by either side stays terminal.
 */
@Service
@Transactional(propagation = Propagation.REQUIRES_NEW)
class IngestionJobService implements IngestionJobStarting, IngestionJobCompleting, IngestionJobFailing,
        IngestionJobDisplaying, IngestionJobProgressRecording {

    private static final Logger log = LoggerFactory.getLogger(IngestionJobService.class);

    private final IngestionJobRepository ingestionJobs;
    private final MessagePublisher messages;

    IngestionJobService(final IngestionJobRepository ingestionJobs, final MessagePublisher messages) {
        this.ingestionJobs = ingestionJobs;
        this.messages = messages;
    }

    @Override
    public IngestionJobId start(final StartIngestionJob command) {
        log.info("Starting ingestion job | documentId={} | knowledgeBaseId={}", command.documentId().asText(),
                command.knowledgeBaseId().asText());

        final Optional<IngestionJob> existing = ingestionJobs.findByDocumentId(command.documentId());

        if (existing.isPresent()) {
            throw new IngestionJobAlreadyExists(existing.get());
        }

        final IngestionJob job = IngestionJob.create(command);
        job.start();

        ingestionJobs.save(job);

        job.events().forEach(messages::publish);
        job.clearEvents();

        log.info("Ingestion job started successfully | jobId={}", job.id().asText());

        return job.id();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<IngestionJob> displayBy(final IngestionJobId jobId) {
        return ingestionJobs.findById(jobId);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<IngestionJob> displayByDocumentId(final DocumentId documentId) {
        return ingestionJobs.findByDocumentId(documentId);
    }

    /**
     * Joins the caller's transaction instead of the class-level {@code REQUIRES_NEW}, so text extraction commits its
     * page texts, this progress and its {@code DocumentTextExtracted} event together.
     */
    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public void markTextExtracted(final IngestionJobId jobId) {
        final IngestionJob job = ingestionJobs.findByIdForUpdate(jobId)
                .orElseThrow(() -> new IllegalStateException("Job not found: " + jobId));

        if (job.textExtracted()) {
            return;
        }

        job.markTextExtracted();

        ingestionJobs.save(job);

        log.info("Ingestion job text extraction recorded | jobId={}", jobId.asText());
    }

    /**
     * Joins the caller's transaction, so document classification commits the document type, this progress and its
     * {@code DocumentClassified} event together, all decided under this row lock.
     */
    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public boolean markDocumentClassified(final IngestionJobId jobId) {
        final IngestionJob job = ingestionJobs.findByIdForUpdate(jobId)
                .orElseThrow(() -> new IllegalStateException("Job not found: " + jobId));

        if (job.isFinished() || job.documentClassified()) {
            log.info("Ingestion job classification already recorded or job finished | jobId={} | status={}",
                    jobId.asText(), job.status());
            return false;
        }

        job.markDocumentClassified();

        ingestionJobs.save(job);

        log.info("Ingestion job document classification recorded | jobId={}", jobId.asText());

        return true;
    }

    @Override
    public void complete(final IngestionJobId jobId) {
        log.info("Completing ingestion job | jobId={}", jobId.asText());

        final IngestionJob job = ingestionJobs.findByIdForUpdate(jobId)
                .orElseThrow(() -> new IllegalStateException("Job not found: " + jobId));

        job.complete();

        ingestionJobs.save(job);

        job.events().forEach(messages::publish);
        job.clearEvents();

        log.info("Ingestion job completed | jobId={}", jobId.asText());
    }

    @Override
    public void fail(final FailIngestionJob command) {
        log.info("Failing ingestion job | jobId={}", command.ingestionJobId().asText());

        final IngestionJob job = ingestionJobs.findByIdForUpdate(command.ingestionJobId())
                .orElseThrow(() -> new IllegalStateException("Job not found: " + command.ingestionJobId()));

        job.fail(command.error());

        ingestionJobs.save(job);

        job.events().forEach(messages::publish);
        job.clearEvents();

        log.info("Ingestion job failed | jobId={}", command.ingestionJobId().asText());
    }
}
