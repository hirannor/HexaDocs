package io.github.hirannor.hexadocs.adapter.extraction.image;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings of the image preprocessing that runs before OCR on the image extraction path (not on PDF pages).
 *
 * @param enabled                 runs the preprocessing at all; when {@code false} the decoded image is recognized as is
 * @param orientation             applies the JPEG EXIF orientation, so photos taken sideways are recognized upright
 * @param backgroundNormalization flattens shadows and uneven lighting by dividing by the estimated paper brightness
 * @param targetTextHeight        median text height in pixels that small text is upscaled to; {@code 0} disables it
 * @param maxScale                upper bound of the upscaling factor
 * @param maxPixels               upper bound of the pixel count of an upscaled image
 * @param deskewMaxAngle          largest skew in degrees that is detected and corrected; {@code 0} disables deskewing
 */
@ConfigurationProperties("image-preprocessing")
public record ImagePreprocessingProperties(
        boolean enabled,
        boolean orientation,
        boolean backgroundNormalization,
        int targetTextHeight,
        double maxScale,
        long maxPixels,
        double deskewMaxAngle
) {

    public ImagePreprocessingProperties {
        if (targetTextHeight < 0) {
            throw new IllegalArgumentException("Target text height must not be negative");
        }

        if (!Double.isFinite(maxScale) || maxScale < 1.0) {
            throw new IllegalArgumentException("Maximum scale must be at least 1");
        }

        if (maxPixels <= 0) {
            throw new IllegalArgumentException("Maximum pixels must be positive");
        }

        if (!Double.isFinite(deskewMaxAngle) || deskewMaxAngle < 0.0 || deskewMaxAngle > 45.0) {
            throw new IllegalArgumentException("Deskew maximum angle must be between 0 and 45 degrees");
        }
    }
}
