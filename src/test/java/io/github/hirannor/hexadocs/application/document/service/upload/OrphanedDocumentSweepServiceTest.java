package io.github.hirannor.hexadocs.application.document.service.upload;

import io.github.hirannor.hexadocs.application.document.port.storage.document.DocumentStorage;
import io.github.hirannor.hexadocs.application.document.port.storage.document.StoredDocument;
import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.document.DocumentMetadataRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OrphanedDocumentSweepServiceTest {

    private DocumentStorage storage;
    private DocumentMetadataRepository metadata;
    private OrphanedDocumentSweepService service;

    @BeforeEach
    void setUp() {
        storage = mock(DocumentStorage.class);
        metadata = mock(DocumentMetadataRepository.class);
        service = new OrphanedDocumentSweepService(storage, metadata, Duration.ofHours(1));
    }

    private StoredDocument stored(final DocumentId id, final Duration age) {
        return new StoredDocument(id, Instant.now().minus(age));
    }

    @Test
    void removesOldOrphan() {
        final DocumentId id = DocumentId.generate();
        when(storage.listStored()).thenReturn(List.of(stored(id, Duration.ofHours(2))));
        when(metadata.existsById(id)).thenReturn(false);

        service.sweep();

        verify(storage).delete(id);
    }

    @Test
    void keepsOrphanWithinGracePeriod() {
        final DocumentId id = DocumentId.generate();
        when(storage.listStored()).thenReturn(List.of(stored(id, Duration.ofMinutes(5))));

        service.sweep();

        verify(storage, never()).delete(any());
    }

    @Test
    void keepsOldEntryWithRegisteredDocument() {
        final DocumentId id = DocumentId.generate();
        when(storage.listStored()).thenReturn(List.of(stored(id, Duration.ofDays(3))));
        when(metadata.existsById(id)).thenReturn(true);

        service.sweep();

        verify(storage, never()).delete(any());
    }

    @Test
    void keepsEntryWhenExistenceCheckFailsAndContinues() {
        final DocumentId failing = DocumentId.generate();
        final DocumentId orphan = DocumentId.generate();
        when(storage.listStored()).thenReturn(List.of(stored(failing, Duration.ofHours(2)),
                stored(orphan, Duration.ofHours(2))));
        when(metadata.existsById(failing)).thenThrow(new IllegalStateException("db down"));
        when(metadata.existsById(orphan)).thenReturn(false);

        service.sweep();

        verify(storage, never()).delete(failing);
        verify(storage).delete(orphan);
    }

    @Test
    void continuesAfterDeleteError() {
        final DocumentId a = DocumentId.generate();
        final DocumentId b = DocumentId.generate();
        when(storage.listStored()).thenReturn(List.of(stored(a, Duration.ofHours(2)), stored(b, Duration.ofHours(2))));
        doThrow(new RuntimeException("io")).when(storage).delete(a);

        service.sweep();

        verify(storage).delete(b);
    }
}
