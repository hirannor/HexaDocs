package io.github.hirannor.hexadocs.adapter.extraction.pdf;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;

/**
 * Registers the PDF text extractor. Its OCR fallback uses the shared
 * {@link io.github.hirannor.hexadocs.infrastructure.ocr.OcrEngine}, which an OCR adapter ({@code adapter.ocr})
 * provides.
 */
@Configuration
@ComponentScan
@ConditionalOnProperty(value = "adapter.extraction",
        havingValue = "hybrid-pdf-text-extractor")
public class HybridPdfTextExtractionConfiguration {
}
