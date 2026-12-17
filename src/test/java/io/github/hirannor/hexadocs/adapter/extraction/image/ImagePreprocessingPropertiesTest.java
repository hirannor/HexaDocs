package io.github.hirannor.hexadocs.adapter.extraction.image;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ImagePreprocessingPropertiesTest {

    @Test
    void acceptsDefaultsAndDisabledSteps() {
        assertThatCode(() -> new ImagePreprocessingProperties(true, true, true, 24, 4.0, 30_000_000L, 15))
                .doesNotThrowAnyException();
        assertThatCode(() -> new ImagePreprocessingProperties(false, false, false, 0, 1.0, 1L, 0))
                .doesNotThrowAnyException();
    }

    @Test
    void rejectsNegativeTargetTextHeight() {
        assertThatThrownBy(() -> new ImagePreprocessingProperties(true, true, true, -1, 4.0, 30_000_000L, 15))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsMaximumScaleBelowOne() {
        assertThatThrownBy(() -> new ImagePreprocessingProperties(true, true, true, 24, 0.5, 30_000_000L, 15))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ImagePreprocessingProperties(true, true, true, 24, Double.NaN, 30_000_000L, 15))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsNonPositiveMaximumPixels() {
        assertThatThrownBy(() -> new ImagePreprocessingProperties(true, true, true, 24, 4.0, 0L, 15))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsDeskewAngleOutOfRange() {
        assertThatThrownBy(() -> new ImagePreprocessingProperties(true, true, true, 24, 4.0, 30_000_000L, -1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ImagePreprocessingProperties(true, true, true, 24, 4.0, 30_000_000L, 46))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
