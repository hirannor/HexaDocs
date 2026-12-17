package io.github.hirannor.hexadocs.application.document.service.extraction;

import io.github.hirannor.hexadocs.application.document.port.extraction.TextExtractor;
import io.github.hirannor.hexadocs.domain.document.DocumentMediaType;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TextExtractorSelectionTest {

    private static final DocumentMediaType PNG = DocumentMediaType.of("image/png");
    private static final DocumentMediaType JPEG = DocumentMediaType.of("image/jpeg");

    @Test
    void selectsTheExtractorRegisteredForTheMediaType() {
        final TextExtractor pdf = extractor(DocumentMediaType.PDF);
        final TextExtractor image = extractor(PNG, JPEG);

        final TextExtractorSelection selection = new TextExtractorSelection(List.of(pdf, image));

        assertThat(selection.forMediaType(DocumentMediaType.PDF)).isSameAs(pdf);
        assertThat(selection.forMediaType(PNG)).isSameAs(image);
        assertThat(selection.forMediaType(JPEG)).isSameAs(image);
    }

    @Test
    void matchesMediaTypesAfterNormalization() {
        final TextExtractor pdf = extractor(DocumentMediaType.PDF);

        final TextExtractorSelection selection = new TextExtractorSelection(List.of(pdf));

        assertThat(selection.forMediaType(DocumentMediaType.of("Application/PDF; version=1.7"))).isSameAs(pdf);
    }

    @Test
    void rejectsMediaTypeWithoutExtractor() {
        final TextExtractorSelection selection = new TextExtractorSelection(List.of(extractor(DocumentMediaType.PDF)));

        assertThatThrownBy(() -> selection.forMediaType(PNG))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("No text extractor registered for media type: image/png");
    }

    @Test
    void requiresAtLeastOneExtractor() {
        assertThatThrownBy(() -> new TextExtractorSelection(List.of()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("No text extractor registered");
    }

    @Test
    void rejectsExtractorWithoutMediaTypes() {
        final TextExtractor empty = extractor();

        assertThatThrownBy(() -> new TextExtractorSelection(List.of(empty)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageStartingWith("Text extractor handles no media type");
    }

    @Test
    void rejectsTwoExtractorsForTheSameMediaType() {
        final List<TextExtractor> extractors = List.of(extractor(DocumentMediaType.PDF),
                extractor(PNG, DocumentMediaType.PDF));

        assertThatThrownBy(() -> new TextExtractorSelection(extractors))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageStartingWith("Media type application/pdf is handled by both");
    }

    private static TextExtractor extractor(final DocumentMediaType... mediaTypes) {
        final TextExtractor extractor = mock(TextExtractor.class);
        when(extractor.mediaTypes()).thenReturn(Set.of(mediaTypes));
        return extractor;
    }
}
