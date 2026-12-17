package io.github.hirannor.hexadocs.adapter.detection.tika;

import io.github.hirannor.hexadocs.domain.document.DocumentMediaType;
import io.github.hirannor.hexadocs.domain.document.UnsupportedDocumentMediaType;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TikaMediaTypeDetectorTest {
    private static final Path SAMPLE_PDF = Path.of("samples", "hexadocs_rag_test.pdf");

    private final TikaMediaTypeDetector detector = new TikaMediaTypeDetector();

    @Test
    void detectsSyntheticImageSamplesByContent() throws Exception {
        final Path dir = Path.of("src", "test", "resources", "io", "github", "hirannor", "hexadocs", "adapter",
                "extraction", "image");

        assertThat(detector.detect(Files.readAllBytes(dir.resolve("sample.jpg")))).isEqualTo(DocumentMediaType.JPEG);
        assertThat(detector.detect(Files.readAllBytes(dir.resolve("sample.png")))).isEqualTo(DocumentMediaType.PNG);
        assertThat(detector.detect(Files.readAllBytes(dir.resolve("sample.gif"))))
                .isEqualTo(DocumentMediaType.of("image/gif"));
    }

    @Test
    void detectsPdfFromItsSignature() throws Exception {
        assertThat(detector.detect(Files.readAllBytes(SAMPLE_PDF))).isEqualTo(DocumentMediaType.PDF);
    }

    @Test
    void detectsPngFromItsSignature() {
        final byte[] png = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0x0D, 'I', 'H', 'D', 'R'};

        assertThat(detector.detect(png)).isEqualTo(DocumentMediaType.of("image/png"));
    }

    @Test
    void textPretendingToBePdfIsNotDetectedAsPdf() {
        final byte[] text = "this is plain text, not a pdf".getBytes(StandardCharsets.UTF_8);

        assertThat(detector.detect(text)).isNotEqualTo(DocumentMediaType.PDF);
    }

    @Test
    void emptyContentIsRejected() {
        assertThatThrownBy(() -> detector.detect(new byte[0])).isInstanceOf(UnsupportedDocumentMediaType.class);
        assertThatThrownBy(() -> detector.detect(null)).isInstanceOf(UnsupportedDocumentMediaType.class);
    }

    @Test
    void undeterminedBinaryContentIsRejected() {
        final byte[] noise = {0x01, 0x02, (byte) 0xFE, (byte) 0xFD, 0x00, 0x7F, (byte) 0x80, 0x03};

        assertThatThrownBy(() -> detector.detect(noise)).isInstanceOf(UnsupportedDocumentMediaType.class);
    }
}
