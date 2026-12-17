package io.github.hirannor.hexadocs.infrastructure.ocr;

import java.awt.image.BufferedImage;

/**
 * Recognizes text in a rendered image. It is shared between the text extraction adapters, so the OCR engine is
 * configured once and every extractor that needs OCR uses the same instance.
 * <p>
 * Implementations must be safe to call from several threads at once.
 */
public interface OcrEngine {

    /**
     * Recognizes the text in the specified image.
     *
     * @param image the image to recognize, for example a PDF page rendered at the extractor's resolution
     * @return the raw recognized text, never {@code null}; empty when no text was recognized
     * @throws IllegalStateException if recognition fails
     */
    String recognize(final BufferedImage image);
}
