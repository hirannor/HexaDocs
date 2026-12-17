package io.github.hirannor.hexadocs.application.document.port.extraction;

import io.github.hirannor.hexadocs.domain.document.DocumentMediaType;

import java.util.List;
import java.util.Set;

/**
 * Extracts textual content from a document file. Each implementation handles a fixed set of media types, and the
 * text extraction stage selects the implementation by the document's recorded media type.
 */
public interface TextExtractor {

    /**
     * @return the media types this extractor handles, not empty; no other extractor may claim any of them
     */
    Set<DocumentMediaType> mediaTypes();

    /**
     * Extracts text from the specified file.
     *
     * @param file the binary content of the document, of one of the {@link #mediaTypes() handled media types}
     * @return the extracted pages
     */
    List<ExtractedPage> extract(final byte[] file);
}
