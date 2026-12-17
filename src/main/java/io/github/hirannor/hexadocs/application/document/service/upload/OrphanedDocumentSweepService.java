package io.github.hirannor.hexadocs.application.document.service.upload;

import io.github.hirannor.hexadocs.application.document.port.storage.document.DocumentStorage;
import io.github.hirannor.hexadocs.application.document.port.storage.document.StoredDocument;
import io.github.hirannor.hexadocs.domain.document.DocumentMetadataRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;

/**
 * Removes stored files that have no registered document, e.g. after a crash between the file write and the commit.
 * <p>
 * Assumption: an upload in flight stores its file before its transaction commits, so the grace period must be longer
 * than the longest upload transaction. Entries newer than the grace period are never removed.
 */
@Service
@ConditionalOnProperty(value = "storage.sweep.enabled", havingValue = "true")
class OrphanedDocumentSweepService {
    private static final Logger LOGGER = LoggerFactory.getLogger(OrphanedDocumentSweepService.class);

    private final DocumentStorage documentStorage;
    private final DocumentMetadataRepository documentMetadata;
    private final Duration gracePeriod;

    OrphanedDocumentSweepService(final DocumentStorage documentStorage,
                                 final DocumentMetadataRepository documentMetadata,
                                 @Value("${storage.sweep.grace-period}") final Duration gracePeriod) {
        this.documentStorage = documentStorage;
        this.documentMetadata = documentMetadata;
        this.gracePeriod = gracePeriod;
    }

    @Scheduled(fixedDelayString = "${storage.sweep.interval}", initialDelayString = "${storage.sweep.interval}")
    void sweep() {
        final Instant cutoff = Instant.now().minus(gracePeriod);
        int removed = 0;

        try {
            for (final StoredDocument stored : documentStorage.listStored()) {
                if (!stored.lastModified().isBefore(cutoff)) {
                    continue;
                }

                try {
                    // If the existence check fails, nothing is deleted.
                    if (documentMetadata.existsById(stored.documentId())) {
                        continue;
                    }

                    documentStorage.delete(stored.documentId());
                    removed++;
                    LOGGER.info("Orphaned stored document removed | documentId={}", stored.documentId().asText());
                } catch (Exception e) {
                    LOGGER.error("Orphan sweep failed for entry | documentId={}", stored.documentId().asText(), e);
                }
            }
        } catch (Exception e) {
            LOGGER.error("Orphan sweep failed", e);
        }

        LOGGER.debug("Orphan sweep finished | removed={}", removed);
    }
}
