package io.github.hirannor.hexadocs.application.document.service.upload;

import io.github.hirannor.hexadocs.application.document.port.detection.MediaTypeDetector;
import io.github.hirannor.hexadocs.application.document.port.storage.document.DocumentFile;
import io.github.hirannor.hexadocs.application.document.port.storage.document.DocumentStorage;
import io.github.hirannor.hexadocs.application.document.usecase.DocumentUploading;
import io.github.hirannor.hexadocs.domain.document.*;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseNotFound;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseRepository;
import io.github.hirannor.hexadocs.infrastructure.messaging.MessagePublisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
@Transactional(propagation = Propagation.REQUIRES_NEW)
class DocumentUploadService implements DocumentUploading {
    private static final Logger LOGGER = LoggerFactory.getLogger(DocumentUploadService.class);

    private final DocumentMetadataRepository documentMetadata;
    private final KnowledgeBaseRepository knowledgeBases;
    private final DocumentStorage documentStorage;
    private final MessagePublisher messages;
    private final MediaTypeDetector mediaTypeDetector;
    private final DocumentMediaTypePolicy mediaTypePolicy;

    DocumentUploadService(final DocumentMetadataRepository documentMetadata,
                          final KnowledgeBaseRepository knowledgeBases, final DocumentStorage documentStorage,
                          final MessagePublisher messages, final MediaTypeDetector mediaTypeDetector,
                          final DocumentMediaTypePolicy mediaTypePolicy) {
        this.documentMetadata = documentMetadata;
        this.knowledgeBases = knowledgeBases;
        this.documentStorage = documentStorage;
        this.messages = messages;
        this.mediaTypeDetector = mediaTypeDetector;
        this.mediaTypePolicy = mediaTypePolicy;
    }

    @Override
    public DocumentId upload(final UploadDocument command, final byte[] content) {
        LOGGER.info("Uploading documentId | name={} | knowledgeBaseId={} | contentType={} | size={}", command.name(),
                command.knowledgeBaseId().asText(), command.contentType(), content != null ? content.length : 0);

        knowledgeBases.findById(command.knowledgeBaseId()).orElseThrow(() -> new KnowledgeBaseNotFound(
                "Knowledge base not found with id " + command.knowledgeBaseId().asText()));

        // The media type comes from the bytes only. The client content type and file name are not trusted.
        final DocumentMediaType mediaType = mediaTypeDetector.detect(content);
        mediaTypePolicy.requireSupported(mediaType);

        final DocumentId id = DocumentId.generate();

        final Document document = Document.register(id, command.knowledgeBaseId(), command.name(),
                FileReference.of(id.asText()), command.language(), mediaType);

        documentMetadata.save(document);

        compensateStoredFileOnRollback(id);

        documentStorage.store(id, DocumentFile.of(command.name(), mediaType, content));

        document.events().forEach(messages::publish);
        document.clearEvents();

        LOGGER.info("Document upload completed successfully | documentId={} | mediaType={}", id.asText(),
                mediaType.value());

        return id;
    }

    /**
     * Deletes the stored file when the transaction is confirmed rolled back, including failures raised at commit.
     * Uncertain outcomes (unknown status) are left to the orphan sweep. A failed delete is logged and never
     * replaces the original error.
     */
    private void compensateStoredFileOnRollback(final DocumentId id) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(final int status) {
                if (status != STATUS_ROLLED_BACK) {
                    return;
                }

                try {
                    documentStorage.delete(id);
                    LOGGER.warn("Upload rolled back, stored file removed | documentId={}", id.asText());
                } catch (Exception e) {
                    LOGGER.error("Upload compensation failed | documentId={}", id.asText(), e);
                }
            }
        });
    }
}
