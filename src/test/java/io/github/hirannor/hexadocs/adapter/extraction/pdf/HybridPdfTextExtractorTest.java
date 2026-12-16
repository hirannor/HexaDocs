package io.github.hirannor.hexadocs.adapter.extraction.pdf;

import io.github.hirannor.hexadocs.application.document.port.extraction.ExtractedPage;
import io.github.hirannor.hexadocs.application.document.port.extraction.ExtractionMethod;
import net.sourceforge.tess4j.ITesseract;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Characterization tests: they pin the current behaviour of {@link HybridPdfTextExtractor}.
 * Tesseract is mocked, so no local OCR installation is needed.
 */
class HybridPdfTextExtractorTest {

    private static final Path SAMPLE_PDF = Path.of("docs", "hexadocs_rag_test.pdf");
    private static final String SNAPSHOT = "hexadocs_rag_test.expected.txt";

    private static final String LONG_NATIVE_TEXT =
            "The quick brown fox jumps over the lazy dog while the extractor reads this native text layer.";
    private static final String SHORT_NATIVE_TEXT = "Short native text 123";

    private ITesseract tesseract;
    private HybridPdfTextExtractor extractor;

    @BeforeEach
    void setUp() {
        tesseract = mock(ITesseract.class);
        extractor = new HybridPdfTextExtractor(tesseract);
    }

    @Test
    void extractsSampleDocumentFromTextLayerWithoutOcr() throws Exception {
        final List<ExtractedPage> pages = extractor.extract(Files.readAllBytes(SAMPLE_PDF));

        assertThat(pages).hasSize(4);
        assertThat(pages).extracting(ExtractedPage::pageNumber).containsExactly(1, 2, 3, 4);
        assertThat(pages).extracting(ExtractedPage::extractionMethod)
                .containsOnly(ExtractionMethod.TEXT_LAYER);
        verifyNoInteractions(tesseract);
    }

    @Test
    void sampleDocumentTextMatchesSnapshot() throws Exception {
        final List<ExtractedPage> pages = extractor.extract(Files.readAllBytes(SAMPLE_PDF));

        assertThat(render(pages)).isEqualTo(normalize(readSnapshot()));
    }

    @Test
    void usesOcrWhenPageHasNoTextLayer() throws Exception {
        when(tesseract.doOCR(any(BufferedImage.class))).thenReturn("Scanned receipt total 42");

        final List<ExtractedPage> pages = extractor.extract(blankPdf());

        assertThat(pages).singleElement().satisfies(page -> {
            assertThat(page.pageNumber()).isEqualTo(1);
            assertThat(page.text()).isEqualTo("Scanned receipt total 42");
            assertThat(page.extractionMethod()).isEqualTo(ExtractionMethod.OCR);
        });
    }

    @Test
    void keepsLongNativeTextWithoutRunningOcr() throws Exception {
        final List<ExtractedPage> pages = extractor.extract(pdf(LONG_NATIVE_TEXT));

        assertThat(pages).singleElement().satisfies(page -> {
            assertThat(page.text()).isEqualTo(LONG_NATIVE_TEXT);
            assertThat(page.extractionMethod()).isEqualTo(ExtractionMethod.TEXT_LAYER);
        });
        verify(tesseract, never()).doOCR(any(BufferedImage.class));
    }

    @Test
    void keepsShortNativeTextWhenOcrFindsLess() throws Exception {
        when(tesseract.doOCR(any(BufferedImage.class))).thenReturn("tiny 1");

        final List<ExtractedPage> pages = extractor.extract(pdf(SHORT_NATIVE_TEXT));

        assertThat(pages).singleElement().satisfies(page -> {
            assertThat(page.text()).isEqualTo(SHORT_NATIVE_TEXT);
            assertThat(page.extractionMethod()).isEqualTo(ExtractionMethod.TEXT_LAYER);
        });
        verify(tesseract, times(1)).doOCR(any(BufferedImage.class));
    }

    @Test
    void keepsShortNativeTextWhenOcrIsBlank() throws Exception {
        when(tesseract.doOCR(any(BufferedImage.class))).thenReturn("  \n ");

        final List<ExtractedPage> pages = extractor.extract(pdf(SHORT_NATIVE_TEXT));

        assertThat(pages).singleElement().satisfies(page -> {
            assertThat(page.text()).isEqualTo(SHORT_NATIVE_TEXT);
            assertThat(page.extractionMethod()).isEqualTo(ExtractionMethod.TEXT_LAYER);
        });
    }

    @Test
    void prefersOcrWhenItFindsMoreThanShortNativeText() throws Exception {
        final String ocrText = "A much longer OCR result with plenty of recognised words and digits 1234567890";
        when(tesseract.doOCR(any(BufferedImage.class))).thenReturn(ocrText);

        final List<ExtractedPage> pages = extractor.extract(pdf(SHORT_NATIVE_TEXT));

        assertThat(pages).singleElement().satisfies(page -> {
            assertThat(page.text()).isEqualTo(ocrText);
            assertThat(page.extractionMethod()).isEqualTo(ExtractionMethod.OCR);
        });
    }

    @Test
    void returnsEmptyOcrPageWhenNeitherSourceYieldsText() throws Exception {
        when(tesseract.doOCR(any(BufferedImage.class))).thenReturn("");

        final List<ExtractedPage> pages = extractor.extract(blankPdf());

        assertThat(pages).singleElement().satisfies(page -> {
            assertThat(page.text()).isEmpty();
            assertThat(page.extractionMethod()).isEqualTo(ExtractionMethod.OCR);
        });
    }

    @Test
    void decidesPerPageInMixedDocuments() throws Exception {
        when(tesseract.doOCR(any(BufferedImage.class))).thenReturn("Scanned page content 99");

        final List<ExtractedPage> pages = extractor.extract(pdf(LONG_NATIVE_TEXT, null));

        assertThat(pages).extracting(ExtractedPage::pageNumber).containsExactly(1, 2);
        assertThat(pages).extracting(ExtractedPage::extractionMethod)
                .containsExactly(ExtractionMethod.TEXT_LAYER, ExtractionMethod.OCR);
        verify(tesseract, times(1)).doOCR(any(BufferedImage.class));
    }

    @Test
    void cleansOcrTextWhitespaceAndNullCharacters() throws Exception {
        when(tesseract.doOCR(any(BufferedImage.class))).thenReturn("  one \t two\r\n\r\n\r\n\r\nthree\u0000  ");

        final List<ExtractedPage> pages = extractor.extract(blankPdf());

        assertThat(pages).singleElement().extracting(ExtractedPage::text).isEqualTo("one two\n\nthree");
    }

    @Test
    void rejectsNullInput() {
        assertThatThrownBy(() -> extractor.extract(null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("PDF is empty");
    }

    @Test
    void rejectsEmptyInput() {
        assertThatThrownBy(() -> extractor.extract(new byte[0]))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("PDF is empty");
    }

    @Test
    void rejectsEncryptedPdfWrappedInExtractionFailure() throws Exception {
        assertThatThrownBy(() -> extractor.extract(encryptedPdf()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("PDF extraction failed")
                .hasRootCauseMessage("Encrypted PDFs are not supported");
        verifyNoInteractions(tesseract);
    }

    @Test
    void rejectsInputThatIsNotAPdf() {
        assertThatThrownBy(() -> extractor.extract("definitely not a pdf".getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("PDF extraction failed");
    }

    private static String render(final List<ExtractedPage> pages) {
        final StringBuilder result = new StringBuilder();

        for (final ExtractedPage page : pages) {
            result.append("=== page ").append(page.pageNumber()).append(' ').append(page.extractionMethod()).append('\n')
                    .append(page.text()).append('\n');
        }

        return normalize(result.toString());
    }

    /**
     * Collapses whitespace runs per line so the snapshot is insensitive to line endings and spacing.
     */
    private static String normalize(final String text) {
        return text.replace("\r\n", "\n").replaceAll("[ \\t]+", " ").replaceAll("\n{2,}", "\n").trim();
    }

    private static String readSnapshot() throws IOException {
        try (final InputStream in = HybridPdfTextExtractorTest.class.getResourceAsStream(SNAPSHOT)) {
            assertThat(in).as("snapshot resource %s", SNAPSHOT).isNotNull();
            return new String(in.readAllBytes(), StandardCharsets.UTF_8)
                    .replaceAll("=== page (\\d+) (\\w+) len=\\d+", "=== page $1 $2");
        }
    }

    /**
     * Builds a PDF with one page per argument. A {@code null} entry produces a blank page without a text layer.
     */
    private static byte[] pdf(final String... pageTexts) throws IOException {
        try (final PDDocument document = new PDDocument(); final ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            for (final String text : pageTexts) {
                final PDPage page = new PDPage();
                document.addPage(page);

                if (text != null) {
                    try (final PDPageContentStream content = new PDPageContentStream(document, page)) {
                        content.beginText();
                        content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                        content.newLineAtOffset(50, 700);
                        content.showText(text);
                        content.endText();
                    }
                }
            }

            document.save(out);
            return out.toByteArray();
        }
    }

    private static byte[] blankPdf() throws IOException {
        return pdf((String) null);
    }

    private static byte[] encryptedPdf() throws IOException {
        try (final PDDocument document = new PDDocument(); final ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            document.addPage(new PDPage());

            final StandardProtectionPolicy policy = new StandardProtectionPolicy("owner-secret", "", new AccessPermission());
            policy.setEncryptionKeyLength(128);
            document.protect(policy);

            document.save(out);
            return out.toByteArray();
        }
    }
}
