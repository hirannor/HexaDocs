package io.github.hirannor.hexadocs.domain.document;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DocumentMediaTypeTest {

    @Test
    void normalizesCaseWhitespaceAndParameters() {
        assertThat(DocumentMediaType.of(" Application/PDF; charset=binary ")).isEqualTo(DocumentMediaType.PDF);
    }

    @Test
    void rejectsBlankAndMalformedValues() {
        assertThatThrownBy(() -> DocumentMediaType.of(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> DocumentMediaType.of(" ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> DocumentMediaType.of("pdf")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> DocumentMediaType.of("/pdf")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> DocumentMediaType.of("application/")).isInstanceOf(IllegalArgumentException.class);
    }
}
