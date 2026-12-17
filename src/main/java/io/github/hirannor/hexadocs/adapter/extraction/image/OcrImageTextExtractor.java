package io.github.hirannor.hexadocs.adapter.extraction.image;

import io.github.hirannor.hexadocs.application.document.port.extraction.ExtractedPage;
import io.github.hirannor.hexadocs.application.document.port.extraction.ExtractionMethod;
import io.github.hirannor.hexadocs.application.document.port.extraction.TextExtractor;
import io.github.hirannor.hexadocs.domain.document.DocumentMediaType;
import io.github.hirannor.hexadocs.infrastructure.ocr.OcrEngine;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/**
 * Extracts the text of a JPEG or PNG image with the shared OCR engine. The decoded image is preprocessed for OCR
 * first ({@link ImagePreprocessor}). An image is one page, extracted with {@link ExtractionMethod#OCR}.
 */
@Component
public class OcrImageTextExtractor implements TextExtractor {

    private static final Logger LOGGER = LoggerFactory.getLogger(OcrImageTextExtractor.class);

    private static final long MAX_PIXELS = 50_000_000L;

    private final OcrEngine ocr;
    private final ImagePreprocessor preprocessor;

    OcrImageTextExtractor(final OcrEngine ocr, final ImagePreprocessor preprocessor) {
        this.ocr = ocr;
        this.preprocessor = preprocessor;
    }

    @Override
    public Set<DocumentMediaType> mediaTypes() {
        return Set.of(DocumentMediaType.JPEG, DocumentMediaType.PNG);
    }

    @Override
    public List<ExtractedPage> extract(final byte[] file) {
        if (file == null || file.length == 0) {
            throw new IllegalArgumentException("Image is empty");
        }

        final BufferedImage image = decode(file);
        BufferedImage prepared = image;

        try {
            prepared = preprocessor.preprocess(file, image);
            final String text = clean(ocr.recognize(prepared));

            LOGGER.debug("Image OCR completed | width={} | height={} | ocrWidth={} | ocrHeight={} | characters={}",
                    image.getWidth(), image.getHeight(), prepared.getWidth(), prepared.getHeight(), text.length());

            if (text.isBlank()) {
                throw new IllegalStateException("No text could be recognized in the image");
            }

            return List.of(new ExtractedPage(1, text, ExtractionMethod.OCR));
        } finally {
            prepared.flush();
            image.flush();
        }
    }

    private BufferedImage decode(final byte[] file) {
        try (final ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(file))) {
            final Iterator<ImageReader> readers = ImageIO.getImageReaders(input);

            if (!readers.hasNext()) {
                throw new IllegalStateException("Image could not be read: unrecognized image data");
            }

            final ImageReader reader = readers.next();

            try {
                reader.setInput(input, true, true);

                final long pixels = (long) reader.getWidth(0) * reader.getHeight(0);

                if (pixels > MAX_PIXELS) {
                    throw new IllegalStateException("Image is too large: " + pixels + " pixels, the limit is "
                            + MAX_PIXELS);
                }

                return flatten(reader.read(0));
            } finally {
                reader.dispose();
            }
        } catch (final IOException | RuntimeException e) {
            if (e instanceof IllegalStateException) {
                throw (IllegalStateException) e;
            }

            throw new IllegalStateException("Image could not be read: " + e.getMessage(), e);
        }
    }

    private BufferedImage flatten(final BufferedImage source) {
        final BufferedImage rgb = new BufferedImage(source.getWidth(), source.getHeight(),
                BufferedImage.TYPE_INT_RGB);
        final Graphics2D graphics = rgb.createGraphics();

        try {
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, rgb.getWidth(), rgb.getHeight());
            graphics.drawImage(source, 0, 0, null);
        } finally {
            graphics.dispose();
            source.flush();
        }

        return rgb;
    }

    private String clean(final String text) {
        if (text == null) {
            return "";
        }

        return text.replace("\u0000", "").replace("\r\n", "\n").replace('\r', '\n').replaceAll("[ \\t]+", " ")
                .replaceAll("\n{3,}", "\n\n").trim();
    }
}
