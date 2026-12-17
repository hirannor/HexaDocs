package io.github.hirannor.hexadocs.adapter.extraction.image;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;

/**
 * Registers the image text extractor (JPEG and PNG). It recognizes text with the shared
 * {@link io.github.hirannor.hexadocs.infrastructure.ocr.OcrEngine}, which an OCR adapter ({@code adapter.ocr})
 * provides.
 */
@Configuration
@ComponentScan
@ConditionalOnProperty(value = "adapter.image-extraction",
        havingValue = "ocr-image-text-extractor")
public class ImageTextExtractionConfiguration {
}
