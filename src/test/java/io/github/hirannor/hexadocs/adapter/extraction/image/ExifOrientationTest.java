package io.github.hirannor.hexadocs.adapter.extraction.image;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.awt.image.BufferedImage;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

class ExifOrientationTest {

    private final ExifOrientation exifOrientation = new ExifOrientation();
    private final byte[] jpeg = TestImages.jpeg(new BufferedImage(8, 4, BufferedImage.TYPE_INT_RGB), 0.9f);

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4, 5, 6, 7, 8})
    void readsBigEndianOrientation(final int orientation) {
        assertThat(exifOrientation.read(TestImages.withExifOrientation(jpeg, orientation, false)))
                .isEqualTo(orientation);
    }

    @ParameterizedTest
    @ValueSource(ints = {3, 6, 8})
    void readsLittleEndianOrientation(final int orientation) {
        assertThat(exifOrientation.read(TestImages.withExifOrientation(jpeg, orientation, true)))
                .isEqualTo(orientation);
    }

    @Test
    void jpegWithoutExifIsUpright() {
        assertThat(exifOrientation.read(jpeg)).isEqualTo(ExifOrientation.UPRIGHT);
    }

    @Test
    void pngIsUpright() {
        assertThat(exifOrientation.read(TestImages.png(new BufferedImage(4, 4, BufferedImage.TYPE_INT_RGB))))
                .isEqualTo(ExifOrientation.UPRIGHT);
    }

    @Test
    void invalidOrientationValueIsUpright() {
        assertThat(exifOrientation.read(TestImages.withExifOrientation(jpeg, 9, false)))
                .isEqualTo(ExifOrientation.UPRIGHT);
    }

    @Test
    void truncatedExifIsUpright() {
        final byte[] withExif = TestImages.withExifOrientation(jpeg, 6, false);
        final int orientationEntryEnd = 2 + 4 + 6 + 8 + 2 + 12;

        for (int length = 0; length < orientationEntryEnd; length++) {
            assertThat(exifOrientation.read(Arrays.copyOf(withExif, length))).isEqualTo(ExifOrientation.UPRIGHT);
        }
    }

    @Test
    void emptyOrMissingInputIsUpright() {
        assertThat(exifOrientation.read(null)).isEqualTo(ExifOrientation.UPRIGHT);
        assertThat(exifOrientation.read(new byte[0])).isEqualTo(ExifOrientation.UPRIGHT);
    }
}
