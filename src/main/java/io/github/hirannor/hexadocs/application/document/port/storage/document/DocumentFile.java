package io.github.hirannor.hexadocs.application.document.port.storage.document;

import io.github.hirannor.hexadocs.domain.document.DocumentMediaType;

/**
 * A document file to store.
 *
 * @param fileName  the name given by the uploader
 * @param mediaType the media type detected from the content
 * @param content   the file content
 */
public record DocumentFile(String fileName, DocumentMediaType mediaType, byte[] content) {
    public static DocumentFile of(String fileName, DocumentMediaType mediaType, byte[] content) {
        return new DocumentFile(fileName, mediaType, content);
    }
}
