package io.github.hirannor.hexadocs.adapter.extraction.image;

import java.awt.image.BufferedImage;
import java.util.Arrays;

/**
 * Flattens shadows, gradients and tinted paper. The paper brightness is estimated per block (a high percentile, so
 * text does not count), smoothed, interpolated per pixel, and every pixel is divided by it. Paper becomes white and
 * text keeps its contrast, so OCR's global threshold works across the whole image.
 */
final class BackgroundNormalizer {

    private static final int MIN_BLOCK_SIZE = 16;
    private static final int BLOCKS_PER_LONG_EDGE = 40;
    private static final double PAPER_PERCENTILE = 0.95;

    BufferedImage normalize(final BufferedImage gray) {
        final int width = gray.getWidth();
        final int height = gray.getHeight();
        final byte[] source = GrayImages.pixels(gray);

        final int block = Math.max(MIN_BLOCK_SIZE, Math.max(width, height) / BLOCKS_PER_LONG_EDGE);
        final int columns = (width + block - 1) / block;
        final int rows = (height + block - 1) / block;
        final double[] paper = smooth(blockPaperBrightness(source, width, height, block, columns, rows), columns,
                rows);

        final BufferedImage normalized = new BufferedImage(width, height, BufferedImage.TYPE_BYTE_GRAY);
        final byte[] target = GrayImages.pixels(normalized);

        for (int y = 0; y < height; y++) {
            final double fy = clamp((y + 0.5) / block - 0.5, rows - 1);
            final int y0 = (int) fy;
            final int y1 = Math.min(rows - 1, y0 + 1);
            final double ty = fy - y0;

            for (int x = 0; x < width; x++) {
                final double fx = clamp((x + 0.5) / block - 0.5, columns - 1);
                final int x0 = (int) fx;
                final int x1 = Math.min(columns - 1, x0 + 1);
                final double tx = fx - x0;

                final double top = paper[y0 * columns + x0] * (1 - tx) + paper[y0 * columns + x1] * tx;
                final double bottom = paper[y1 * columns + x0] * (1 - tx) + paper[y1 * columns + x1] * tx;
                final double background = Math.max(1.0, top * (1 - ty) + bottom * ty);

                final long value = Math.round(GrayImages.value(source[y * width + x]) * 255.0 / background);
                target[y * width + x] = (byte) Math.min(255, value);
            }
        }

        return normalized;
    }

    private double[] blockPaperBrightness(final byte[] source, final int width, final int height, final int block,
                                          final int columns, final int rows) {
        final double[] paper = new double[columns * rows];
        final int[] histogram = new int[256];

        for (int row = 0; row < rows; row++) {
            for (int column = 0; column < columns; column++) {
                Arrays.fill(histogram, 0);
                int count = 0;

                for (int y = row * block; y < Math.min(height, (row + 1) * block); y++) {
                    for (int x = column * block; x < Math.min(width, (column + 1) * block); x++) {
                        histogram[GrayImages.value(source[y * width + x])]++;
                        count++;
                    }
                }

                paper[row * columns + column] = percentile(histogram, count);
            }
        }

        return paper;
    }

    private int percentile(final int[] histogram, final int count) {
        long accumulated = 0;

        for (int i = 0; i < histogram.length; i++) {
            accumulated += histogram[i];

            if (accumulated >= count * PAPER_PERCENTILE) {
                return i;
            }
        }

        return 255;
    }

    private double[] smooth(final double[] paper, final int columns, final int rows) {
        final double[] smoothed = new double[paper.length];

        for (int row = 0; row < rows; row++) {
            for (int column = 0; column < columns; column++) {
                double sum = 0;
                int count = 0;

                for (int dy = -1; dy <= 1; dy++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        final int r = row + dy;
                        final int c = column + dx;

                        if (r >= 0 && r < rows && c >= 0 && c < columns) {
                            sum += paper[r * columns + c];
                            count++;
                        }
                    }
                }

                smoothed[row * columns + column] = sum / count;
            }
        }

        return smoothed;
    }

    private double clamp(final double value, final int max) {
        return Math.max(0, Math.min(max, value));
    }
}
