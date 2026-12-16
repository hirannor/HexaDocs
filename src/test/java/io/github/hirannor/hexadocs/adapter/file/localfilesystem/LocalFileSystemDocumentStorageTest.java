package io.github.hirannor.hexadocs.adapter.file.localfilesystem;

import io.github.hirannor.hexadocs.application.document.port.storage.document.DocumentFile;
import io.github.hirannor.hexadocs.application.document.port.storage.document.StoredDocument;
import io.github.hirannor.hexadocs.domain.document.DocumentId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

class LocalFileSystemDocumentStorageTest {

    @TempDir
    Path root;

    private LocalFileSystemDocumentStorage storage() {
        return new LocalFileSystemDocumentStorage(new LocalFileSystemDocumentStorageConfigurationProperties(root.toString()));
    }

    @Test
    void deleteIsSafeWhenNothingWasStored() {
        assertThatCode(() -> storage().delete(DocumentId.generate())).doesNotThrowAnyException();
    }

    @Test
    void deleteRemovesPartiallyWrittenEntry() throws Exception {
        final DocumentId id = DocumentId.generate();
        Files.createDirectories(root.resolve(id.asText()));

        storage().delete(id);

        assertThat(root.resolve(id.asText())).doesNotExist();
    }

    @Test
    void storeThenDeleteLeavesNothing() {
        final DocumentId id = DocumentId.generate();
        final var storage = storage();
        storage.store(id, DocumentFile.of("a", "application/pdf", new byte[]{1}));

        storage.delete(id);

        assertThat(storage.listStored()).isEmpty();
    }

    @Test
    void listStoredReturnsOnlyUuidDirectoriesAndSkipsOthers() throws Exception {
        final DocumentId id = DocumentId.generate();
        final var storage = storage();
        storage.store(id, DocumentFile.of("a", "application/pdf", new byte[]{1}));
        Files.createDirectories(root.resolve("not-a-uuid"));
        Files.writeString(root.resolve(DocumentId.generate().asText()), "a file, not a directory");

        final List<StoredDocument> stored = storage.listStored();

        assertThat(stored).extracting(StoredDocument::documentId).containsExactly(id);
    }

    @Test
    void listStoredSkipsSymbolicLinks() throws Exception {
        final Path outside = Files.createTempDirectory("outside");
        try {
            Files.createSymbolicLink(root.resolve(DocumentId.generate().asText()), outside);
        } catch (UnsupportedOperationException | java.io.IOException e) {
            return; // symlinks not permitted on this machine
        }

        assertThat(storage().listStored()).isEmpty();
        Files.deleteIfExists(outside);
    }

    @Test
    void listStoredIsEmptyWhenRootIsMissing() {
        final var storage = new LocalFileSystemDocumentStorage(
                new LocalFileSystemDocumentStorageConfigurationProperties(root.resolve("missing").toString()));

        assertThat(storage.listStored()).isEmpty();
    }
}
