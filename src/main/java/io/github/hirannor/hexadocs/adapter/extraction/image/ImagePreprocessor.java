package io.github.hirannor.hexadocs.adapter.extraction.image;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.awt.image.BufferedImage;
import java.util.OptionalDouble;

/**
 * Prepares a decoded image for OCR: EXIF orientation, grayscale, background normalization, upscaling of small text
 * and deskewing, in that order. The steps and their defaults were chosen by measurement (see
 * {@code docs/OCR-PREPROCESSING.md}); each can be switched off in {@link ImagePreprocessingProperties}.
 * Thresholding is left to the OCR engine.
 */
@Component
class ImagePreprocessor {

    private static final Logger LOGGER = LoggerFactory.getLogger(ImagePreprocessor.class);

    private static final double MIN_SCALE = 1.15;
    private static final double MIN_SKEW_ANGLE = 0.3;

    private final ImagePreprocessingProperties properties;
    private final ExifOrientation exifOrientation;
    private final BackgroundNormalizer backgroundNormalizer;
    private final TextHeightEstimator textHeightEstimator;
    private final SkewDetector skewDetector;

    ImagePreprocessor(final ImagePreprocessingProperties properties) {
        this.properties = properties;
        this.exifOrientation = new ExifOrientation();
        this.backgroundNormalizer = new BackgroundNormalizer();
        this.textHeightEstimator = new TextHeightEstimator();
        this.skewDetector = new SkewDetector();
    }

    /**
     * @param file  the encoded image, read for its EXIF orientation
     * @param image the decoded image
     * @return the image to recognize: the input itself when preprocessing is disabled, otherwise a new grayscale image.
     * The input is never modified; the caller flushes it
     */
    BufferedImage preprocess(final byte[] file, final BufferedImage image) {
        if (!properties.enabled()) {
            return image;
        }

        final long started = System.nanoTime();

        BufferedImage current = GrayImages.toGray(image);

        final int orientation = properties.orientation() ? exifOrientation.read(file) : ExifOrientation.UPRIGHT;
        current = replace(current, GrayImages.orient(current, orientation));

        if (properties.backgroundNormalization()) {
            current = replace(current, backgroundNormalizer.normalize(current));
        }

        final OptionalDouble textHeight = properties.targetTextHeight() > 0
                ? textHeightEstimator.estimate(current)
                : OptionalDouble.empty();
        final double scale = scaleFactor(current, textHeight);

        if (scale > 1.0) {
            current = replace(current, GrayImages.scale(current, scale));
        }

        final double skew = properties.deskewMaxAngle() > 0
                ? skewDetector.detect(current, properties.deskewMaxAngle())
                : 0.0;

        if (Math.abs(skew) >= MIN_SKEW_ANGLE) {
            current = replace(current, GrayImages.rotate(current, -skew));
        }

        LOGGER.debug("Image preprocessed | orientation={} | textHeight={} | scale={} | skew={} | width={} | height={}"
                        + " | millis={}", orientation, textHeight.isPresent() ? textHeight.getAsDouble() : "unknown",
                Math.round(scale * 100.0) / 100.0, skew, current.getWidth(), current.getHeight(),
                (System.nanoTime() - started) / 1_000_000);

        return current;
    }

    private double scaleFactor(final BufferedImage gray, final OptionalDouble textHeight) {
        if (textHeight.isEmpty()) {
            return 1.0;
        }

        final double pixels = (double) gray.getWidth() * gray.getHeight();
        final double pixelLimit = Math.sqrt(properties.maxPixels() / pixels);
        final double factor = Math.min(Math.min(properties.targetTextHeight() / textHeight.getAsDouble(),
                properties.maxScale()), pixelLimit);

        return factor >= MIN_SCALE ? factor : 1.0;
    }

    private BufferedImage replace(final BufferedImage previous, final BufferedImage next) {
        if (next != previous) {
            previous.flush();
        }

        return next;
    }
}
