package io.github.hirannor.hexadocs.adapter.extraction.image;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.awt.image.BufferedImage;

import static org.assertj.core.api.Assertions.assertThat;

class GrayImagesTest {

    @Test
    void convertsRgbToLuma() {
        final BufferedImage rgb = new BufferedImage(3, 1, BufferedImage.TYPE_INT_RGB);
        rgb.setRGB(0, 0, 0xffffff);
        rgb.setRGB(1, 0, 0x000000);
        rgb.setRGB(2, 0, 0xff0000);

        final BufferedImage gray = GrayImages.toGray(rgb);

        assertThat(gray.getType()).isEqualTo(BufferedImage.TYPE_BYTE_GRAY);
        assertThat(GrayImages.pixels(gray)).containsExactly((byte) 255, (byte) 0, (byte) 76);
    }

    /**
     * The stored 3x2 image has a black marker in its top-left pixel. After applying the orientation, the marker is
     * where the upright image has it.
     */
    @ParameterizedTest
    @CsvSource({
            "1, 3, 2, 0, 0",
            "2, 3, 2, 2, 0",
            "3, 3, 2, 2, 1",
            "4, 3, 2, 0, 1",
            "5, 2, 3, 0, 0",
            "6, 2, 3, 1, 0",
            "7, 2, 3, 1, 2",
            "8, 2, 3, 0, 2"})
    void appliesExifOrientation(final int orientation, final int width, final int height, final int markerX,
                                final int markerY) {
        final BufferedImage stored = TestImages.gray(3, 2, 255);
        GrayImages.pixels(stored)[0] = 0;

        final BufferedImage upright = GrayImages.orient(stored, orientation);

        assertThat(upright.getWidth()).isEqualTo(width);
        assertThat(upright.getHeight()).isEqualTo(height);
        final byte[] pixels = GrayImages.pixels(upright);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                final int expected = x == markerX && y == markerY ? 0 : 255;
                assertThat(GrayImages.value(pixels[y * width + x])).as("pixel %d,%d", x, y).isEqualTo(expected);
            }
        }
    }

    @Test
    void rotationGrowsTheCanvasAndFillsCornersWithWhite() {
        final BufferedImage rotated = GrayImages.rotate(TestImages.gray(100, 50, 128), 30);

        assertThat(rotated.getWidth()).isEqualTo(112);
        assertThat(rotated.getHeight()).isEqualTo(93);
        assertThat(GrayImages.value(GrayImages.pixels(rotated)[0])).isEqualTo(255);
        assertThat(rotated.getRaster().getSample(56, 46, 0)).isBetween(120, 136);
    }

    @Test
    void scalesBothDimensionsAndKeepsGrayLevels() {
        final BufferedImage scaled = GrayImages.scale(TestImages.gray(40, 20, 128), 2.5);

        assertThat(scaled.getWidth()).isEqualTo(100);
        assertThat(scaled.getHeight()).isEqualTo(50);
        assertThat(scaled.getRaster().getSample(50, 25, 0)).isBetween(120, 136);
    }

    @Test
    void otsuSeparatesInkFromPaper() {
        final BufferedImage image = TestImages.gray(10, 10, 230);
        final byte[] pixels = GrayImages.pixels(image);
        for (int i = 0; i < 20; i++) {
            pixels[i] = 40;
        }

        assertThat(GrayImages.otsuThreshold(pixels)).isBetween(40, 229);
    }
}
