package io.github.hirannor.hexadocs.adapter.extraction.image;

import java.awt.image.BufferedImage;

/**
 * Detects the skew of text lines with a projection profile: ink pixels are projected onto the vertical axis at each
 * candidate angle, and the angle whose profile changes most sharply between neighbouring rows (text lines separated by
 * gaps) wins. Angles are searched in 0.5 degree steps, then refined in 0.1 degree steps.
 */
final class SkewDetector {

    private static final int MAX_SAMPLED_EDGE = 1200;
    private static final int MIN_INK_POINTS = 100;
    private static final double MAX_INK_RATIO = 0.5;
    private static final double COARSE_STEP = 0.5;
    private static final double FINE_STEP = 0.1;

    /**
     * @param gray     the grayscale image
     * @param maxAngle the largest skew in degrees to search for, in both directions
     * @return the clockwise skew in degrees; rotating the image by its negative straightens the text lines. {@code 0}
     * when no skew is found or the image has too little or too much ink
     */
    double detect(final BufferedImage gray, final double maxAngle) {
        final int width = gray.getWidth();
        final int height = gray.getHeight();
        final byte[] pixels = GrayImages.pixels(gray);
        final int threshold = GrayImages.otsuThreshold(pixels);
        final int step = Math.max(1, Math.max(width, height) / MAX_SAMPLED_EDGE);

        final int sampledWidth = (width + step - 1) / step;
        final int sampledHeight = (height + step - 1) / step;
        final int[] xs = new int[sampledWidth * sampledHeight];
        final int[] ys = new int[xs.length];
        int count = 0;

        for (int y = 0; y < height; y += step) {
            for (int x = 0; x < width; x += step) {
                if (GrayImages.value(pixels[y * width + x]) <= threshold) {
                    xs[count] = x / step;
                    ys[count] = y / step;
                    count++;
                }
            }
        }

        if (count < MIN_INK_POINTS || count > xs.length * MAX_INK_RATIO) {
            return 0.0;
        }

        double best = 0.0;
        double bestScore = score(xs, ys, count, 0.0, sampledWidth, sampledHeight);

        for (double angle = -maxAngle; angle <= maxAngle; angle += COARSE_STEP) {
            final double score = score(xs, ys, count, angle, sampledWidth, sampledHeight);

            if (score > bestScore) {
                bestScore = score;
                best = angle;
            }
        }

        final double coarse = best;

        for (double angle = coarse - COARSE_STEP; angle <= coarse + COARSE_STEP; angle += FINE_STEP) {
            if (Math.abs(angle) > maxAngle) {
                continue;
            }

            final double score = score(xs, ys, count, angle, sampledWidth, sampledHeight);

            if (score > bestScore) {
                bestScore = score;
                best = angle;
            }
        }

        return Math.round(best * 10.0) / 10.0;
    }

    private double score(final int[] xs, final int[] ys, final int count, final double degrees, final int width,
                         final int height) {
        final double radians = Math.toRadians(degrees);
        final double sin = Math.sin(radians);
        final double cos = Math.cos(radians);
        final int offset = width + 1;
        final int[] rows = new int[height + 2 * offset + 2];

        for (int i = 0; i < count; i++) {
            final int row = (int) Math.round(ys[i] * cos - xs[i] * sin) + offset;

            if (row >= 0 && row < rows.length) {
                rows[row]++;
            }
        }

        double score = 0.0;

        for (int i = 1; i < rows.length; i++) {
            final double difference = rows[i] - rows[i - 1];
            score += difference * difference;
        }

        return score;
    }
}
