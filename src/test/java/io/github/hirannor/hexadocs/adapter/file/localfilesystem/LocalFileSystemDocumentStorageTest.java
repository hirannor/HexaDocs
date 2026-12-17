package io.github.hirannor.hexadocs.adapter.file.localfilesystem;

import io.github.hirannor.hexadocs.application.document.port.storage.document.DocumentFile;
import io.github.hirannor.hexadocs.application.document.port.storage.document.StoredDocument;
import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.document.DocumentMediaType;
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
    void storesAndLoadsImagesByMediaType() {
        final DocumentId jpeg = DocumentId.generate();
        final DocumentId png = DocumentId.generate();

        storage().store(jpeg, DocumentFile.of("photo", DocumentMediaType.JPEG, new byte[]{1, 2}));
        storage().store(png, DocumentFile.of("scan", DocumentMediaType.PNG, new byte[]{3}));

        assertThat(storage().loadById(jpeg, DocumentMediaType.JPEG)).contains(new byte[]{1, 2});
        assertThat(storage().loadById(png, DocumentMediaType.PNG)).contains(new byte[]{3});
        assertThat(root.resolve(jpeg.asText()).resolve("photo.jpg")).exists();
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
        storage.store(id, DocumentFile.of("a", DocumentMediaType.PDF, new byte[]{1}));

        storage.delete(id);

        assertThat(storage.listStored()).isEmpty();
    }

    @Test
    void storedPdfIsLoadedByItsMediaType() {
        final DocumentId id = DocumentId.generate();
        final var storage = storage();
        storage.store(id, DocumentFile.of("report", DocumentMediaType.PDF, new byte[]{1, 2, 3}));

        assertThat(storage.loadById(id, DocumentMediaType.PDF)).hasValue(new byte[]{1, 2, 3});
        assertThat(root.resolve(id.asText()).resolve("report.pdf")).exists();
    }

    @Test
    void previouslyStoredPdfRemainsLoadable() throws Exception {
        final DocumentId id = DocumentId.generate();
        Files.createDirectories(root.resolve(id.asText()));
        Files.write(root.resolve(id.asText()).resolve("legacy_name.pdf"), new byte[]{9});

        assertThat(storage().loadById(id, DocumentMediaType.PDF)).hasValue(new byte[]{9});
    }

    @Test
    void loadIsEmptyWhenNothingWasStored() {
        assertThat(storage().loadById(DocumentId.generate(), DocumentMediaType.PDF)).isEmpty();
    }

    @Test
    void mediaTypeWithoutStorageFormatIsRejectedAndNothingIsWritten() {
        final DocumentId id = DocumentId.generate();
        final var storage = storage();

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> storage
                        .store(id, DocumentFile.of("a", DocumentMediaType.of("image/gif"), new byte[]{1})))
                .isInstanceOf(IllegalArgumentException.class);

        assertThat(storage.exists(id)).isFalse();
    }

    @Test
    void listStoredReturnsOnlyUuidDirectoriesAndSkipsOthers() throws Exception {
        final DocumentId id = DocumentId.generate();
        final var storage = storage();
        storage.store(id, DocumentFile.of("a", DocumentMediaType.PDF, new byte[]{1}));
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
