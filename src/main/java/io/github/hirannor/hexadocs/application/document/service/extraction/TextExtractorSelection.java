package io.github.hirannor.hexadocs.application.document.service.extraction;

import io.github.hirannor.hexadocs.application.document.port.extraction.TextExtractor;
import io.github.hirannor.hexadocs.domain.document.DocumentMediaType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Selects the {@link TextExtractor} for a document's media type from the registered extractors. Each media type
 * belongs to exactly one extractor; the registry is checked and logged once, at startup.
 */
@Component
class TextExtractorSelection {
    private static final Logger LOGGER = LoggerFactory.getLogger(TextExtractorSelection.class);

    private final Map<DocumentMediaType, TextExtractor> extractors;

    TextExtractorSelection(final List<TextExtractor> extractors) {
        if (extractors == null || extractors.isEmpty()) {
            throw new IllegalStateException("No text extractor registered");
        }

        final Map<DocumentMediaType, TextExtractor> byMediaType = new HashMap<>();

        for (final TextExtractor extractor : extractors) {
            if (extractor.mediaTypes() == null || extractor.mediaTypes().isEmpty()) {
                throw new IllegalStateException(
                        "Text extractor handles no media type: " + extractor.getClass().getSimpleName());
            }

            for (final DocumentMediaType mediaType : extractor.mediaTypes()) {
                final TextExtractor previous = byMediaType.putIfAbsent(mediaType, extractor);

                if (previous != null) {
                    throw new IllegalStateException("Media type " + mediaType.value() + " is handled by both "
                            + previous.getClass().getSimpleName() + " and " + extractor.getClass().getSimpleName());
                }
            }

            LOGGER.info("Text extractor registered | extractor={} | mediaTypes={}",
                    extractor.getClass().getSimpleName(),
                    extractor.mediaTypes().stream().map(DocumentMediaType::value).sorted().toList());
        }

        this.extractors = Map.copyOf(byMediaType);
    }

    /**
     * @throws IllegalStateException if no extractor is registered for the media type
     */
    TextExtractor forMediaType(final DocumentMediaType mediaType) {
        final TextExtractor extractor = extractors.get(mediaType);

        if (extractor == null) {
            throw new IllegalStateException("No text extractor registered for media type: " + mediaType.value());
        }

        return extractor;
    }
}
