package io.github.hirannor.hexadocs.adapter.extraction.image;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.awt.image.BufferedImage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class SkewDetectorTest {

    private final SkewDetector detector = new SkewDetector();
    private final BufferedImage upright = GrayImages.toGray(TestImages.paragraph(24));

    @ParameterizedTest
    @ValueSource(doubles = {-12.0, -5.0, -2.5, 3.0, 8.0})
    void detectsClockwiseSkew(final double degrees) {
        final BufferedImage skewed = GrayImages.rotate(upright, degrees);

        assertThat(detector.detect(skewed, 15)).isCloseTo(degrees, within(0.3));
    }

    @Test
    void uprightTextHasNoSkew() {
        assertThat(detector.detect(upright, 15)).isCloseTo(0.0, within(0.2));
    }

    @Test
    void doesNotSearchBeyondTheMaximumAngle() {
        final BufferedImage skewed = GrayImages.rotate(upright, 10);

        assertThat(Math.abs(detector.detect(skewed, 5))).isLessThanOrEqualTo(5.0);
    }

    @Test
    void blankImageHasNoSkew() {
        assertThat(detector.detect(TestImages.gray(300, 200, 255), 15)).isZero();
    }
}
