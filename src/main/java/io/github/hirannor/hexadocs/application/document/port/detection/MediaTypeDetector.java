package io.github.hirannor.hexadocs.application.document.port.detection;

import io.github.hirannor.hexadocs.domain.document.DocumentMediaType;
import io.github.hirannor.hexadocs.domain.document.UnsupportedDocumentMediaType;

/**
 * Determines the media type of a file from its content (file signature). The client-supplied content type and the
 * file name are never consulted.
 */
public interface MediaTypeDetector {

    /**
     * Detects the media type of the given content.
     *
     * @param content the file content
     * @return the detected media type
     * @throws UnsupportedDocumentMediaType if the content is empty or its type cannot be determined
     */
    DocumentMediaType detect(final byte[] content);
}
