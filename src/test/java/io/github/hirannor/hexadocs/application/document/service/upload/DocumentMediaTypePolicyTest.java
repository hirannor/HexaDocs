package io.github.hirannor.hexadocs.application.document.service.upload;

import io.github.hirannor.hexadocs.domain.document.DocumentMediaType;
import io.github.hirannor.hexadocs.domain.document.UnsupportedDocumentMediaType;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DocumentMediaTypePolicyTest {

    @Test
    void acceptsConfiguredTypesAndRejectsOthersWithAClearMessage() {
        final DocumentMediaTypePolicy policy = new DocumentMediaTypePolicy("application/pdf");

        assertThatCode(() -> policy.requireSupported(DocumentMediaType.PDF)).doesNotThrowAnyException();
        assertThatThrownBy(() -> policy.requireSupported(DocumentMediaType.of("image/png")))
                .isInstanceOf(UnsupportedDocumentMediaType.class)
                .hasMessageContaining("image/png").hasMessageContaining("application/pdf");
    }

    @Test
    void parsesACommaSeparatedList() {
        final DocumentMediaTypePolicy policy = new DocumentMediaTypePolicy(" application/pdf , image/png ");

        assertThatCode(() -> policy.requireSupported(DocumentMediaType.of("image/png"))).doesNotThrowAnyException();
    }

    @Test
    void emptyConfigurationIsRejected() {
        assertThatThrownBy(() -> new DocumentMediaTypePolicy(" , ")).isInstanceOf(IllegalArgumentException.class);
    }
}
