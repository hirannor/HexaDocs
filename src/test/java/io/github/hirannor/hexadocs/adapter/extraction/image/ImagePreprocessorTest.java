package io.github.hirannor.hexadocs.adapter.extraction.image;

import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class ImagePreprocessorTest {

    private static final long NO_PIXEL_LIMIT = Long.MAX_VALUE;

    @Test
    void disabledPreprocessingReturnsTheDecodedImage() {
        final BufferedImage image = TestImages.paragraph(12);

        final BufferedImage result = preprocessor(false, true, true, 24, 4.0, NO_PIXEL_LIMIT, 15)
                .preprocess(TestImages.png(image), image);

        assertThat(result).isSameAs(image);
    }

    @Test
    void producesGrayscaleAndLeavesTheInputUnchanged() {
        final BufferedImage image = TestImages.paragraph(24);
        final int before = image.getRGB(0, 0);

        final BufferedImage result = defaults().preprocess(TestImages.png(image), image);

        assertThat(result.getType()).isEqualTo(BufferedImage.TYPE_BYTE_GRAY);
        assertThat(image.getType()).isEqualTo(BufferedImage.TYPE_INT_RGB);
        assertThat(image.getRGB(0, 0)).isEqualTo(before);
    }

    @Test
    void appliesTheExifOrientation() {
        final BufferedImage stored = TestImages.paragraph(24);
        final byte[] file = TestImages.withExifOrientation(TestImages.jpeg(stored, 0.9f), 6, false);

        final BufferedImage result = preprocessor(true, true, false, 0, 1.0, NO_PIXEL_LIMIT, 0)
                .preprocess(file, stored);

        assertThat(result.getWidth()).isEqualTo(stored.getHeight());
        assertThat(result.getHeight()).isEqualTo(stored.getWidth());
    }

    @Test
    void ignoresTheExifOrientationWhenDisabled() {
        final BufferedImage stored = TestImages.paragraph(24);
        final byte[] file = TestImages.withExifOrientation(TestImages.jpeg(stored, 0.9f), 6, false);

        final BufferedImage result = preprocessor(true, false, false, 0, 1.0, NO_PIXEL_LIMIT, 0)
                .preprocess(file, stored);

        assertThat(result.getWidth()).isEqualTo(stored.getWidth());
    }

    @Test
    void upscalesSmallText() {
        final BufferedImage image = TestImages.paragraph(10);

        final BufferedImage result = preprocessor(true, true, true, 24, 4.0, NO_PIXEL_LIMIT, 0)
                .preprocess(TestImages.png(image), image);

        assertThat(result.getWidth()).isGreaterThan(image.getWidth() * 2);
        assertThat(result.getWidth()).isLessThanOrEqualTo(image.getWidth() * 4);
    }

    @Test
    void upscalingIsBoundedByTheMaximumScale() {
        final BufferedImage image = TestImages.paragraph(10);

        final BufferedImage result = preprocessor(true, true, true, 24, 1.5, NO_PIXEL_LIMIT, 0)
                .preprocess(TestImages.png(image), image);

        assertThat(result.getWidth()).isEqualTo((int) Math.round(image.getWidth() * 1.5));
    }

    @Test
    void upscalingIsBoundedByTheMaximumPixels() {
        final BufferedImage image = TestImages.paragraph(10);
        final long maxPixels = (long) image.getWidth() * image.getHeight() * 2;

        final BufferedImage result = preprocessor(true, true, true, 24, 4.0, maxPixels, 0)
                .preprocess(TestImages.png(image), image);

        assertThat((long) result.getWidth() * result.getHeight()).isLessThanOrEqualTo(maxPixels + result.getWidth()
                + result.getHeight() + 1);
        assertThat(result.getWidth()).isGreaterThan(image.getWidth());
    }

    @Test
    void doesNotScaleTextThatIsLargeEnough() {
        final BufferedImage image = TestImages.paragraph(48);

        final BufferedImage result = defaults().preprocess(TestImages.png(image), image);

        assertThat(result.getWidth()).isEqualTo(image.getWidth());
        assertThat(result.getHeight()).isEqualTo(image.getHeight());
    }

    @Test
    void straightensSkewedText() {
        final BufferedImage skewed = rgb(GrayImages.rotate(GrayImages.toGray(TestImages.paragraph(24)), 6));

        final BufferedImage result = defaults().preprocess(TestImages.png(skewed), skewed);

        assertThat(new SkewDetector().detect(result, 15)).isCloseTo(0.0, within(0.3));
    }

    @Test
    void leavesSkewAloneWhenDeskewingIsDisabled() {
        final BufferedImage skewed = rgb(GrayImages.rotate(GrayImages.toGray(TestImages.paragraph(24)), 6));

        final BufferedImage result = preprocessor(true, true, true, 24, 4.0, NO_PIXEL_LIMIT, 0)
                .preprocess(TestImages.png(skewed), skewed);

        assertThat(new SkewDetector().detect(result, 15)).isCloseTo(6.0, within(0.3));
    }

    private static ImagePreprocessor defaults() {
        return preprocessor(true, true, true, 24, 4.0, 30_000_000L, 15);
    }

    private static ImagePreprocessor preprocessor(final boolean enabled, final boolean orientation,
                                                  final boolean backgroundNormalization, final int targetTextHeight,
                                                  final double maxScale, final long maxPixels,
                                                  final double deskewMaxAngle) {
        return new ImagePreprocessor(new ImagePreprocessingProperties(enabled, orientation, backgroundNormalization,
                targetTextHeight, maxScale, maxPixels, deskewMaxAngle));
    }

    private static BufferedImage rgb(final BufferedImage gray) {
        final BufferedImage rgb = new BufferedImage(gray.getWidth(), gray.getHeight(), BufferedImage.TYPE_INT_RGB);
        rgb.getGraphics().drawImage(gray, 0, 0, null);
        return rgb;
    }
}
