package io.github.hirannor.hexadocs.domain.document;

/**
 * Raised when the content of an uploaded file is not of a supported media type, or its type cannot be determined.
 */
public class UnsupportedDocumentMediaType extends RuntimeException {

    public UnsupportedDocumentMediaType(final String message) {
        super(message);
    }
}
