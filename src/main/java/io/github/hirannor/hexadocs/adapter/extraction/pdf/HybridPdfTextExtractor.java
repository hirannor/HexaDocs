package io.github.hirannor.hexadocs.adapter.extraction.pdf;

import io.github.hirannor.hexadocs.application.document.port.extraction.ExtractedPage;
import io.github.hirannor.hexadocs.application.document.port.extraction.ExtractionMethod;
import io.github.hirannor.hexadocs.application.document.port.extraction.TextExtractor;
import io.github.hirannor.hexadocs.domain.document.DocumentMediaType;
import io.github.hirannor.hexadocs.infrastructure.ocr.OcrEngine;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@Component
public class HybridPdfTextExtractor implements TextExtractor {

    private static final Logger LOGGER = LoggerFactory.getLogger(HybridPdfTextExtractor.class);

    private static final int OCR_DPI = 300;
    private static final int MIN_ALPHANUMERIC_CHARACTERS = 50;
    private static final double MAX_REPLACEMENT_RATIO = 0.02;

    private final OcrEngine ocr;

    public HybridPdfTextExtractor(final OcrEngine ocr) {
        this.ocr = ocr;
    }

    @Override
    public Set<DocumentMediaType> mediaTypes() {
        return Set.of(DocumentMediaType.PDF);
    }

    @Override
    public List<ExtractedPage> extract(final byte[] file) {
        if (file == null || file.length == 0) {
            throw new IllegalArgumentException("PDF is empty");
        }

        try (final PDDocument document = Loader.loadPDF(file)) {
            if (document.isEncrypted()) {
                throw new IllegalStateException("Encrypted PDFs are not supported");
            }

            return extractPages(document);

        } catch (final Exception e) {
            throw new IllegalStateException("PDF extraction failed", e);
        }
    }

    private List<ExtractedPage> extractPages(final PDDocument document) throws Exception {
        final PDFRenderer renderer = new PDFRenderer(document);
        final PDFTextStripper stripper = createTextStripper();
        final List<ExtractedPage> pages = new ArrayList<>(document.getNumberOfPages());

        for (int pageIndex = 0; pageIndex < document.getNumberOfPages(); pageIndex++) {
            final int pageNumber = pageIndex + 1;
            final String extractedText = clean(extractText(document, stripper, pageIndex));

            if (isUsableText(extractedText)) {
                LOGGER.debug("PDF text layer extracted | page={} | characters={}", pageNumber, extractedText.length());

                pages.add(new ExtractedPage(pageNumber, extractedText, ExtractionMethod.TEXT_LAYER));
                continue;
            }

            LOGGER.debug("PDF text layer insufficient, falling back to OCR | page={}", pageNumber);

            final String ocrText = clean(extractWithOcr(renderer, pageIndex));

            if (hasAcceptableTextQuality(extractedText) && (!hasAcceptableTextQuality(ocrText) || countAlphanumericCharacters(extractedText) >= countAlphanumericCharacters(ocrText))) {
                LOGGER.debug("Preserving native PDF text | page={} | characters={}", pageNumber, extractedText.length());

                pages.add(new ExtractedPage(pageNumber, extractedText, ExtractionMethod.TEXT_LAYER));
                continue;
            }

            LOGGER.debug("OCR completed | page={} | characters={}", pageNumber, ocrText.length());

            if (ocrText.isBlank()) {
                LOGGER.debug("No text extracted from page | page={}", pageNumber);
            }

            pages.add(new ExtractedPage(pageNumber, ocrText, ExtractionMethod.OCR));
        }

        return pages;
    }

    private PDFTextStripper createTextStripper() throws Exception {
        final PDFTextStripper stripper = new PDFTextStripper();

        stripper.setSortByPosition(true);
        stripper.setShouldSeparateByBeads(true);

        return stripper;
    }

    private String extractText(final PDDocument document, final PDFTextStripper stripper, final int pageIndex) throws Exception {
        stripper.setStartPage(pageIndex + 1);
        stripper.setEndPage(pageIndex + 1);

        return stripper.getText(document);
    }

    private String extractWithOcr(final PDFRenderer renderer, final int pageIndex) throws Exception {
        final BufferedImage image = renderer.renderImageWithDPI(pageIndex, OCR_DPI, ImageType.RGB);

        try {
            return ocr.recognize(image);
        } finally {
            image.flush();
        }
    }

    private boolean isUsableText(final String text) {
        return hasAcceptableTextQuality(text) && countAlphanumericCharacters(text) >= MIN_ALPHANUMERIC_CHARACTERS;
    }

    private boolean hasAcceptableTextQuality(final String text) {
        if (text == null || text.isBlank()) {
            return false;
        }

        final long replacementCharacters = text.codePoints().filter(character -> character == '\uFFFD').count();
        final long characterCount = text.codePointCount(0, text.length());
        final double replacementRatio = (double) replacementCharacters / characterCount;

        return replacementRatio <= MAX_REPLACEMENT_RATIO && countAlphanumericCharacters(text) > 0;
    }

    private long countAlphanumericCharacters(final String text) {
        return text.codePoints().filter(Character::isLetterOrDigit).count();
    }

    private String clean(final String text) {
        if (text == null) {
            return "";
        }

        return text.replace("\u0000", "").replace("\r\n", "\n").replace('\r', '\n').replaceAll("[ \\t]+", " ").replaceAll("\n{3,}", "\n\n").trim();
    }
}