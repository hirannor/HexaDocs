package io.github.hirannor.hexadocs.adapter.extraction.image;

import org.assertj.core.data.Percentage;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;

import static org.assertj.core.api.Assertions.assertThat;

class BackgroundNormalizerTest {

    private final BackgroundNormalizer normalizer = new BackgroundNormalizer();

    @Test
    void flattensAShadowGradientAndKeepsTextDark() {
        final BufferedImage gray = GrayImages.toGray(TestImages.paragraph(24));
        final int width = gray.getWidth();
        final byte[] pixels = GrayImages.pixels(gray);
        for (int i = 0; i < pixels.length; i++) {
            final double light = 1.0 - 0.65 * (i % width) / (double) width;
            pixels[i] = (byte) (int) Math.round(GrayImages.value(pixels[i]) * light);
        }
        final int shadowedPaper = GrayImages.value(pixels[width - 1]);
        assertThat(shadowedPaper).isLessThan(100);

        final BufferedImage normalized = normalizer.normalize(gray);

        final byte[] result = GrayImages.pixels(normalized);
        assertThat(GrayImages.value(result[0])).isGreaterThanOrEqualTo(235);
        assertThat(GrayImages.value(result[width - 1])).isGreaterThanOrEqualTo(235);
        assertThat(darkPixels(result)).isCloseTo(darkPixels(GrayImages.pixels(GrayImages.toGray(
                TestImages.paragraph(24)))), Percentage.withPercentage(15));
    }

    @Test
    void leavesAWhitePageWhite() {
        final BufferedImage normalized = normalizer.normalize(TestImages.gray(64, 64, 255));

        for (final byte pixel : GrayImages.pixels(normalized)) {
            assertThat(GrayImages.value(pixel)).isEqualTo(255);
        }
    }

    @Test
    void handlesImagesSmallerThanOneBlock() {
        final BufferedImage normalized = normalizer.normalize(TestImages.gray(3, 2, 200));

        assertThat(normalized.getWidth()).isEqualTo(3);
        assertThat(GrayImages.value(GrayImages.pixels(normalized)[0])).isEqualTo(255);
    }

    private static long darkPixels(final byte[] pixels) {
        long dark = 0;
        for (final byte pixel : pixels) {
            if (GrayImages.value(pixel) < 128) {
                dark++;
            }
        }
        return dark;
    }
}
