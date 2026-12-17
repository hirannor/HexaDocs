package io.github.hirannor.hexadocs.adapter.ocr.tesseract;

import net.sourceforge.tess4j.ITesseract;
import net.sourceforge.tess4j.TesseractException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tesseract is mocked, so no local OCR installation is needed.
 */
class TesseractOcrEngineTest {

    private ITesseract tesseract;
    private TesseractOcrEngine engine;
    private BufferedImage image;

    @BeforeEach
    void setUp() {
        tesseract = mock(ITesseract.class);
        engine = new TesseractOcrEngine(tesseract);
        image = new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB);
    }

    @Test
    void returnsTheRecognizedTextUnchanged() throws Exception {
        when(tesseract.doOCR(image)).thenReturn("  Scanned receipt\r\ntotal 42  ");

        assertThat(engine.recognize(image)).isEqualTo("  Scanned receipt\r\ntotal 42  ");
        verify(tesseract).doOCR(image);
    }

    @Test
    void returnsEmptyTextWhenTesseractReturnsNull() throws Exception {
        when(tesseract.doOCR(image)).thenReturn(null);

        assertThat(engine.recognize(image)).isEmpty();
    }

    @Test
    void wrapsTesseractFailureKeepingTheCause() throws Exception {
        final TesseractException failure = new TesseractException("engine crashed");
        when(tesseract.doOCR(image)).thenThrow(failure);

        assertThatThrownBy(() -> engine.recognize(image))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("OCR failed")
                .hasCause(failure);
    }
}
