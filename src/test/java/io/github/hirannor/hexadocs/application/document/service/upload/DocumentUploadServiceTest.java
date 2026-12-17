package io.github.hirannor.hexadocs.application.document.service.upload;

import io.github.hirannor.hexadocs.application.document.port.detection.MediaTypeDetector;
import io.github.hirannor.hexadocs.application.document.port.storage.document.DocumentFile;
import io.github.hirannor.hexadocs.application.document.port.storage.document.DocumentStorage;
import io.github.hirannor.hexadocs.application.document.port.storage.document.StoredDocument;
import io.github.hirannor.hexadocs.domain.document.Document;
import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.document.DocumentLanguage;
import io.github.hirannor.hexadocs.domain.document.DocumentMediaType;
import io.github.hirannor.hexadocs.domain.document.DocumentMetadataRepository;
import io.github.hirannor.hexadocs.domain.document.UnsupportedDocumentMediaType;
import io.github.hirannor.hexadocs.domain.document.UploadDocument;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBase;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseNotFound;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseRepository;
import io.github.hirannor.hexadocs.infrastructure.messaging.MessagePublisher;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentCaptor.forClass;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class DocumentUploadServiceTest {

    private final KnowledgeBaseId knowledgeBaseId = KnowledgeBaseId.generate();

    private DocumentMetadataRepository metadata;
    private KnowledgeBaseRepository knowledgeBases;
    private DocumentStorage storage;
    private MessagePublisher messages;
    private MediaTypeDetector detector;

    @BeforeEach
    void setUp() {
        metadata = mock(DocumentMetadataRepository.class);
        knowledgeBases = mock(KnowledgeBaseRepository.class);
        storage = mock(DocumentStorage.class);
        messages = mock(MessagePublisher.class);
        detector = mock(MediaTypeDetector.class);
        when(detector.detect(any())).thenReturn(DocumentMediaType.PDF);
        when(knowledgeBases.findById(any())).thenReturn(Optional.of(mock(KnowledgeBase.class)));
        TransactionSynchronizationManager.initSynchronization();
    }

    @AfterEach
    void tearDown() {
        TransactionSynchronizationManager.clearSynchronization();
    }

    private DocumentUploadService service(final DocumentStorage documentStorage) {
        return new DocumentUploadService(metadata, knowledgeBases, documentStorage, messages, detector,
                new DocumentMediaTypePolicy("application/pdf"));
    }

    private UploadDocument command() {
        return UploadDocument.issue(knowledgeBaseId, "file", "application/pdf", DocumentLanguage.ENGLISH);
    }

    private void complete(final int status) {
        TransactionSynchronizationManager.getSynchronizations().forEach(s -> s.afterCompletion(status));
    }

    @Test
    void unknownKnowledgeBaseIsRejectedAsNotFound() {
        when(knowledgeBases.findById(any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service(storage).upload(command(), new byte[]{1}))
                .isInstanceOf(KnowledgeBaseNotFound.class);

        verifyNoInteractions(metadata, storage, messages);
    }

    @Test
    void mediaTypeIsDetectedFromContentNotFromTheClientContentType() {
        final UploadDocument mislabelled = UploadDocument.issue(knowledgeBaseId, "photo.png", "image/png",
                DocumentLanguage.ENGLISH);

        service(storage).upload(mislabelled, new byte[]{1});

        final var document = forClass(Document.class);
        verify(metadata).save(document.capture());
        assertThat(document.getValue().mediaType()).isEqualTo(DocumentMediaType.PDF);
        final var file = forClass(DocumentFile.class);
        verify(storage).store(any(DocumentId.class), file.capture());
        assertThat(file.getValue().mediaType()).isEqualTo(DocumentMediaType.PDF);
    }

    @Test
    void contentOfAnUnsupportedTypeIsRejectedBeforeAnythingIsCreated() {
        when(detector.detect(any())).thenReturn(DocumentMediaType.of("image/png"));

        assertThatThrownBy(() -> service(storage).upload(command(), new byte[]{1}))
                .isInstanceOf(UnsupportedDocumentMediaType.class).hasMessageContaining("image/png");

        verifyNoInteractions(metadata, storage, messages);
    }

    @Test
    void undetectableContentIsRejectedBeforeAnythingIsCreated() {
        when(detector.detect(any())).thenThrow(new UnsupportedDocumentMediaType("could not be determined"));

        assertThatThrownBy(() -> service(storage).upload(command(), new byte[]{1}))
                .isInstanceOf(UnsupportedDocumentMediaType.class);

        verifyNoInteractions(metadata, storage, messages);
    }

    @Test
    void publishFailureThenRollbackDeletesStoredFile() {
        doThrow(new IllegalStateException("broker down")).when(messages).publish(any());

        assertThatThrownBy(() -> service(storage).upload(command(), new byte[]{1}))
                .hasMessage("broker down");
        complete(TransactionSynchronization.STATUS_ROLLED_BACK);

        verify(storage).delete(any(DocumentId.class));
    }

    @Test
    void commitFailureRollbackDeletesStoredFile() {
        final DocumentId id = service(storage).upload(command(), new byte[]{1});

        complete(TransactionSynchronization.STATUS_ROLLED_BACK);

        verify(storage).delete(id);
    }

    @Test
    void committedUploadKeepsFile() {
        service(storage).upload(command(), new byte[]{1});

        complete(TransactionSynchronization.STATUS_COMMITTED);

        verify(storage, never()).delete(any());
    }

    @Test
    void unknownOutcomeKeepsFileForTheSweep() {
        service(storage).upload(command(), new byte[]{1});

        complete(TransactionSynchronization.STATUS_UNKNOWN);

        verify(storage, never()).delete(any());
    }

    @Test
    void compensationFailureDoesNotMaskOriginalError() {
        doThrow(new IllegalStateException("broker down")).when(messages).publish(any());
        doThrow(new RuntimeException("disk gone")).when(storage).delete(any());

        assertThatThrownBy(() -> service(storage).upload(command(), new byte[]{1}))
                .hasMessage("broker down");

        org.assertj.core.api.Assertions.assertThatCode(() -> complete(TransactionSynchronization.STATUS_ROLLED_BACK))
                .doesNotThrowAnyException();
    }

    @Test
    void noFileRemainsInTemporaryDirectoryAfterForcedFailure(@TempDir final Path dir) throws Exception {
        final DocumentStorage fileBacked = new DocumentStorage() {
            public void store(final DocumentId id, final DocumentFile f) {
                try {
                    Files.createDirectories(dir.resolve(id.asText()));
                    Files.write(dir.resolve(id.asText()).resolve("a.pdf"), f.content());
                } catch (java.io.IOException e) {
                    throw new RuntimeException(e);
                }
            }

            public Optional<byte[]> loadById(final DocumentId id, final DocumentMediaType mediaType) {
                return Optional.empty();
            }

            public void delete(final DocumentId id) {
                try (var walk = Files.walk(dir.resolve(id.asText()))) {
                    walk.sorted(java.util.Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
                } catch (java.io.IOException e) {
                    throw new RuntimeException(e);
                }
            }

            public boolean exists(final DocumentId id) {
                return Files.exists(dir.resolve(id.asText()));
            }

            public List<StoredDocument> listStored() {
                return List.of();
            }
        };
        doThrow(new IllegalStateException("broker down")).when(messages).publish(any());

        assertThatThrownBy(() -> service(fileBacked).upload(command(), new byte[]{1}));
        complete(TransactionSynchronization.STATUS_ROLLED_BACK);

        try (var entries = Files.list(dir)) {
            assertThat(entries).isEmpty();
        }
    }
}
