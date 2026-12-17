package io.github.hirannor.hexadocs.adapter.extraction.image;

import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.BitSet;
import java.util.OptionalDouble;

/**
 * Estimates the text size of a grayscale image as the median height of its ink components (8-connected regions at or
 * below Otsu's threshold). Specks, lines, frames and the image border are ignored.
 */
final class TextHeightEstimator {

    private static final int MIN_COMPONENT_HEIGHT = 4;
    private static final int MIN_COMPONENT_AREA = 8;
    private static final int MIN_COMPONENTS = 10;
    private static final double MAX_INK_RATIO = 0.5;

    /**
     * @return the median component height in pixels, or empty when the image has too few text-like components or is
     * mostly dark (for example light text on a dark background)
     */
    OptionalDouble estimate(final BufferedImage gray) {
        final int width = gray.getWidth();
        final int height = gray.getHeight();
        final byte[] pixels = GrayImages.pixels(gray);
        final int threshold = GrayImages.otsuThreshold(pixels);

        if (inkRatio(pixels, threshold) > MAX_INK_RATIO) {
            return OptionalDouble.empty();
        }

        final BitSet visited = new BitSet(pixels.length);
        int[] stack = new int[1024];
        int[] heights = new int[256];
        int components = 0;

        for (int start = 0; start < pixels.length; start++) {
            if (visited.get(start) || GrayImages.value(pixels[start]) > threshold) {
                continue;
            }

            visited.set(start);
            stack[0] = start;
            int top = 1;
            int area = 0;
            int minX = Integer.MAX_VALUE;
            int maxX = -1;
            int minY = Integer.MAX_VALUE;
            int maxY = -1;

            while (top > 0) {
                final int current = stack[--top];
                final int cx = current % width;
                final int cy = current / width;
                area++;
                minX = Math.min(minX, cx);
                maxX = Math.max(maxX, cx);
                minY = Math.min(minY, cy);
                maxY = Math.max(maxY, cy);

                for (int dy = -1; dy <= 1; dy++) {
                    final int ny = cy + dy;

                    if (ny < 0 || ny >= height) {
                        continue;
                    }

                    for (int dx = -1; dx <= 1; dx++) {
                        final int nx = cx + dx;

                        if (nx < 0 || nx >= width) {
                            continue;
                        }

                        final int neighbour = ny * width + nx;

                        if (!visited.get(neighbour) && GrayImages.value(pixels[neighbour]) <= threshold) {
                            visited.set(neighbour);

                            if (top == stack.length) {
                                stack = Arrays.copyOf(stack, stack.length * 2);
                            }

                            stack[top++] = neighbour;
                        }
                    }
                }
            }

            final int componentHeight = maxY - minY + 1;
            final int componentWidth = maxX - minX + 1;

            if (componentHeight >= MIN_COMPONENT_HEIGHT && area >= MIN_COMPONENT_AREA
                    && componentHeight < height / 5 && componentWidth < width / 3) {
                if (components == heights.length) {
                    heights = Arrays.copyOf(heights, heights.length * 2);
                }

                heights[components++] = componentHeight;
            }
        }

        if (components < MIN_COMPONENTS) {
            return OptionalDouble.empty();
        }

        Arrays.sort(heights, 0, components);
        return OptionalDouble.of(heights[components / 2]);
    }

    private double inkRatio(final byte[] pixels, final int threshold) {
        long ink = 0;

        for (final byte pixel : pixels) {
            if (GrayImages.value(pixel) <= threshold) {
                ink++;
            }
        }

        return pixels.length == 0 ? 1.0 : ink / (double) pixels.length;
    }
}
