package io.github.hirannor.hexadocs.adapter.extraction.image;

import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.util.OptionalDouble;

import static org.assertj.core.api.Assertions.assertThat;

class TextHeightEstimatorTest {

    private final TextHeightEstimator estimator = new TextHeightEstimator();

    @Test
    void estimateGrowsWithTheFontSize() {
        final double small = estimate(TestImages.paragraph(12)).orElseThrow();
        final double large = estimate(TestImages.paragraph(48)).orElseThrow();

        assertThat(small).isBetween(5.0, 12.0);
        assertThat(large).isBetween(20.0, 48.0);
        assertThat(large / small).isBetween(3.0, 5.0);
    }

    @Test
    void blankImageHasNoEstimate() {
        assertThat(estimator.estimate(TestImages.gray(200, 100, 255))).isEmpty();
    }

    @Test
    void mostlyDarkImageHasNoEstimate() {
        final BufferedImage inverted = GrayImages.toGray(TestImages.paragraph(24));
        final byte[] pixels = GrayImages.pixels(inverted);
        for (int i = 0; i < pixels.length; i++) {
            pixels[i] = (byte) (255 - GrayImages.value(pixels[i]));
        }

        assertThat(estimator.estimate(inverted)).isEmpty();
    }

    private OptionalDouble estimate(final BufferedImage rgb) {
        return estimator.estimate(GrayImages.toGray(rgb));
    }
}
