package io.github.hirannor.hexadocs.adapter.file.localfilesystem;

import io.github.hirannor.hexadocs.application.document.port.storage.document.DocumentFile;
import io.github.hirannor.hexadocs.application.document.port.storage.document.DocumentStorage;
import io.github.hirannor.hexadocs.application.document.port.storage.document.StoredDocument;
import io.github.hirannor.hexadocs.domain.document.DocumentId;
import org.springframework.stereotype.Component;
import io.github.hirannor.hexadocs.domain.document.DocumentMediaType;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.nio.file.LinkOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

@Component
class LocalFileSystemDocumentStorage implements DocumentStorage {
    private static final Map<DocumentMediaType, String> EXTENSIONS = Map.of(DocumentMediaType.PDF, ".pdf",
            DocumentMediaType.JPEG, ".jpg", DocumentMediaType.PNG, ".png");

    private final String rootPath;

    LocalFileSystemDocumentStorage(final LocalFileSystemDocumentStorageConfigurationProperties config) {
        this.rootPath = config.getLocalFileSystemPath();
    }

    @Override
    public void store(final DocumentId documentId, final DocumentFile file) {
        validateDocument(file);
        final String extension = extensionOf(file.mediaType());

        try {
            final Path dir = Paths.get(rootPath).resolve(documentId.asText());
            Files.createDirectories(dir);

            final String fileName = sanitizeFileName(file.fileName()) + extension;

            final Path target = dir.resolve(fileName);

            Files.write(target, file.content(), StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING,
                    StandardOpenOption.WRITE);

        } catch (IOException e) {
            throw new RuntimeException("Failed to store document " + documentId, e);
        }
    }

    @Override
    public Optional<byte[]> loadById(final DocumentId documentId, final DocumentMediaType mediaType) {
        final String extension = extensionOf(mediaType);

        try {
            final Path dir = Paths.get(rootPath).resolve(documentId.asText());

            if (!Files.exists(dir)) {
                return Optional.empty();
            }

            try (var stream = Files.list(dir)) {
                return stream.filter(Files::isRegularFile).filter(path -> path.toString().endsWith(extension)).findFirst()
                        .map(this::readToBytes);
            }

        } catch (IOException e) {
            throw new RuntimeException("Failed to load document " + documentId, e);
        }
    }

    @Override
    public void delete(final DocumentId documentId) {
        try {
            final Path dir = Paths.get(rootPath).resolve(documentId.asText());

            if (!Files.exists(dir)) {
                return;
            }

            try (final var walk = Files.walk(dir)) {
                walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                    try {
                        Files.deleteIfExists(path);
                    } catch (IOException e) {
                        throw new RuntimeException(e);
                    }
                });
            }

        } catch (IOException e) {
            throw new RuntimeException("Failed to delete document " + documentId, e);
        }
    }

    @Override
    public boolean exists(final DocumentId documentId) {
        return Files.exists(Paths.get(rootPath).resolve(documentId.asText()));
    }

    @Override
    public List<StoredDocument> listStored() {
        final Path root = Paths.get(rootPath);
        final List<StoredDocument> stored = new ArrayList<>();

        if (!Files.isDirectory(root)) {
            return stored;
        }

        try (var entries = Files.list(root)) {
            entries.forEach(entry -> toStoredDocument(entry).ifPresent(stored::add));
        } catch (IOException e) {
            throw new RuntimeException("Failed to list stored documents", e);
        }

        return stored;
    }

    private Optional<StoredDocument> toStoredDocument(final Path entry) {
        // Only real directories directly under the root; symbolic links are never followed.
        if (!Files.isDirectory(entry, LinkOption.NOFOLLOW_LINKS)) {
            return Optional.empty();
        }

        try {
            final DocumentId id = DocumentId.from(entry.getFileName().toString());
            final Instant modified = Files.getLastModifiedTime(entry, LinkOption.NOFOLLOW_LINKS).toInstant();
            return Optional.of(new StoredDocument(id, modified));
        } catch (IllegalArgumentException | IOException e) {
            return Optional.empty();
        }
    }

    private String extensionOf(final DocumentMediaType mediaType) {
        final String extension = mediaType == null ? null : EXTENSIONS.get(mediaType);

        if (extension == null) {
            throw new IllegalArgumentException("No storage format for media type: "
                    + (mediaType == null ? null : mediaType.value()));
        }

        return extension;
    }

    private void validateDocument(final DocumentFile file) {
        if (file == null || file.content() == null || file.content().length == 0) {
            throw new IllegalArgumentException("File is empty");
        }

        if (file.mediaType() == null) {
            throw new IllegalArgumentException("Media type is required");
        }
    }

    private byte[] readToBytes(final Path path) {
        try {
            return Files.readAllBytes(path);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    private Supplier<IllegalStateException> failBecausePdfFileWasNotFoundBy(final DocumentId documentId) {
        return () -> new IllegalStateException("PDF file not found for document " + documentId);
    }

    private String sanitizeFileName(final String name) {
        if (name == null || name.isBlank()) {
            return "document";
        }

        return name.replaceAll("[^a-zA-Z0-9-_]", "_").toLowerCase();
    }
}
