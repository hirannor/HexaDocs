package io.github.hirannor.hexadocs.adapter.extraction.image;

import io.github.hirannor.hexadocs.application.document.port.extraction.ExtractedPage;
import io.github.hirannor.hexadocs.application.document.port.extraction.ExtractionMethod;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class OcrImageTextExtractorTest {

    private OcrEngineStub ocr;
    private OcrImageTextExtractor extractor;

    @BeforeEach
    void setUp() {
        ocr = new OcrEngineStub();
        extractor = new OcrImageTextExtractor(ocr.engine, new ImagePreprocessor(
                new ImagePreprocessingProperties(false, true, true, 24, 4.0, 30_000_000L, 15)));
    }

    @Test
    void recognizesThePreprocessedImage() {
        ocr.returns("Hello");
        final OcrImageTextExtractor preprocessing = new OcrImageTextExtractor(ocr.engine, new ImagePreprocessor(
                new ImagePreprocessingProperties(true, true, true, 24, 4.0, 30_000_000L, 15)));
        final BufferedImage stored = TestImages.paragraph(24);

        preprocessing.extract(TestImages.withExifOrientation(TestImages.jpeg(stored, 0.9f), 6, false));

        assertThat(ocr.lastImage.getType()).isEqualTo(BufferedImage.TYPE_BYTE_GRAY);
        assertThat(ocr.lastImage.getHeight()).isGreaterThan(ocr.lastImage.getWidth());
    }

    @Test
    void declaresJpegAndPng() {
        assertThat(extractor.mediaTypes()).extracting(type -> type.value())
                .containsExactlyInAnyOrder("image/jpeg", "image/png");
    }

    @Test
    void extractsPngAsOneOcrPage() throws IOException {
        ocr.returns("  Hello   receipt\r\n\r\n\r\n\r\ntotal 12  ");

        final List<ExtractedPage> pages = extractor.extract(image("png", BufferedImage.TYPE_INT_RGB));

        assertThat(pages).containsExactly(new ExtractedPage(1, "Hello receipt\n\ntotal 12", ExtractionMethod.OCR));
    }

    @Test
    void extractsJpegAsOneOcrPage() throws IOException {
        ocr.returns("Hello jpeg");

        final List<ExtractedPage> pages = extractor.extract(image("jpg", BufferedImage.TYPE_INT_RGB));

        assertThat(pages).containsExactly(new ExtractedPage(1, "Hello jpeg", ExtractionMethod.OCR));
    }

    @Test
    void flattensTransparencyOntoWhite() throws IOException {
        ocr.returns("text");

        extractor.extract(image("png", BufferedImage.TYPE_INT_ARGB));

        assertThat(ocr.lastImage.getType()).isEqualTo(BufferedImage.TYPE_INT_RGB);
        assertThat(ocr.lastImage.getRGB(0, 0)).isEqualTo(Color.WHITE.getRGB());
    }

    @Test
    void failsWhenNoTextIsRecognized() throws IOException {
        ocr.returns("  \n ");

        assertThatThrownBy(() -> extractor.extract(image("png", BufferedImage.TYPE_INT_RGB)))
                .isInstanceOf(IllegalStateException.class).hasMessage("No text could be recognized in the image");
    }

    @Test
    void failsWhenBytesAreNotAnImage() {
        assertThatThrownBy(() -> extractor.extract("not an image".getBytes()))
                .isInstanceOf(IllegalStateException.class).hasMessageStartingWith("Image could not be read");
        verifyNoInteractions(ocr.engine);
    }

    @Test
    void rejectsEmptyInput() {
        assertThatThrownBy(() -> extractor.extract(new byte[0])).isInstanceOf(IllegalArgumentException.class);
    }

    private byte[] image(final String format, final int type) throws IOException {
        final BufferedImage image = new BufferedImage(40, 20, type);
        final Graphics2D graphics = image.createGraphics();
        if (type == BufferedImage.TYPE_INT_RGB) {
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, 40, 20);
        }
        graphics.setColor(Color.BLACK);
        graphics.fillRect(10, 5, 10, 10);
        graphics.dispose();

        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, format, out);
        return out.toByteArray();
    }

    private static final class OcrEngineStub {
        final io.github.hirannor.hexadocs.infrastructure.ocr.OcrEngine engine =
                mock(io.github.hirannor.hexadocs.infrastructure.ocr.OcrEngine.class);
        BufferedImage lastImage;

        void returns(final String text) {
            when(engine.recognize(any())).thenAnswer(invocation -> {
                lastImage = invocation.getArgument(0);
                return text;
            });
        }
    }
}
