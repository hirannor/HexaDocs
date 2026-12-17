package io.github.hirannor.hexadocs.adapter.ocr.tesseract;

import io.github.hirannor.hexadocs.infrastructure.ocr.OcrEngine;
import net.sourceforge.tess4j.ITesseract;
import net.sourceforge.tess4j.TesseractException;
import org.springframework.stereotype.Component;

import java.awt.image.BufferedImage;

/**
 * Recognizes text with one shared Tesseract instance. Tesseract is not thread-safe, so calls are serialized on that
 * instance.
 */
@Component
class TesseractOcrEngine implements OcrEngine {
    private final ITesseract tesseract;

    TesseractOcrEngine(final ITesseract tesseract) {
        this.tesseract = tesseract;
    }

    @Override
    public String recognize(final BufferedImage image) {
        final String text;

        try {
            synchronized (tesseract) {
                text = tesseract.doOCR(image);
            }
        } catch (final TesseractException e) {
            throw new IllegalStateException("OCR failed", e);
        }

        return text == null ? "" : text;
    }
}
