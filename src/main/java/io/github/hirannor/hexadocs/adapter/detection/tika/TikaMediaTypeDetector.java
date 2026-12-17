package io.github.hirannor.hexadocs.adapter.detection.tika;

import io.github.hirannor.hexadocs.application.document.port.detection.MediaTypeDetector;
import io.github.hirannor.hexadocs.domain.document.DocumentMediaType;
import io.github.hirannor.hexadocs.domain.document.UnsupportedDocumentMediaType;
import org.apache.tika.Tika;
import org.springframework.stereotype.Component;

/**
 * Detects the media type from the file signature with Apache Tika. Only the bytes are passed to Tika, so the file
 * name and the client content type cannot influence the result.
 */
@Component
class TikaMediaTypeDetector implements MediaTypeDetector {
    private static final String UNDETERMINED = "application/octet-stream";

    private final Tika tika;

    TikaMediaTypeDetector() {
        this.tika = new Tika();
    }

    @Override
    public DocumentMediaType detect(final byte[] content) {
        if (content == null || content.length == 0) {
            throw new UnsupportedDocumentMediaType("The uploaded file is empty");
        }

        final String detected = tika.detect(content);

        if (detected == null || UNDETERMINED.equals(detected)) {
            throw new UnsupportedDocumentMediaType("The type of the uploaded file could not be determined");
        }

        return DocumentMediaType.of(detected);
    }
}
