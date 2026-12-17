package io.github.hirannor.hexadocs.application.document.service.upload;

import io.github.hirannor.hexadocs.domain.document.DocumentMediaType;
import io.github.hirannor.hexadocs.domain.document.UnsupportedDocumentMediaType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The configured set of media types that may be uploaded ({@code document.supported-media-types}).
 */
@Component
class DocumentMediaTypePolicy {
    private final Set<DocumentMediaType> supported;

    DocumentMediaTypePolicy(@Value("${document.supported-media-types}") final String supportedMediaTypes) {
        this.supported = Arrays.stream(supportedMediaTypes.split(",")).map(String::trim).filter(s -> !s.isEmpty())
                .map(DocumentMediaType::of).collect(Collectors.toUnmodifiableSet());

        if (supported.isEmpty()) {
            throw new IllegalArgumentException("document.supported-media-types must list at least one media type");
        }
    }

    /**
     * @throws UnsupportedDocumentMediaType if the media type is not in the supported set
     */
    void requireSupported(final DocumentMediaType mediaType) {
        if (!supported.contains(mediaType)) {
            throw new UnsupportedDocumentMediaType("Unsupported file type: " + mediaType.value() + ". Supported: "
                    + supported.stream().map(DocumentMediaType::value).sorted().collect(Collectors.joining(", ")));
        }
    }
}
