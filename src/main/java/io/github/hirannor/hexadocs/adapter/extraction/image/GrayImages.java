package io.github.hirannor.hexadocs.adapter.extraction.image;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;

/**
 * Operations on 8-bit grayscale images ({@link BufferedImage#TYPE_BYTE_GRAY}, 0 = black, 255 = white) used by the
 * image preprocessing. Every operation returns a new image and leaves its input unchanged.
 */
final class GrayImages {

    private GrayImages() {
    }

    static BufferedImage toGray(final BufferedImage source) {
        final int width = source.getWidth();
        final int height = source.getHeight();
        final BufferedImage gray = new BufferedImage(width, height, BufferedImage.TYPE_BYTE_GRAY);
        final byte[] target = pixels(gray);
        final int[] row = new int[width];

        for (int y = 0; y < height; y++) {
            source.getRGB(0, y, width, 1, row, 0, width);

            for (int x = 0; x < width; x++) {
                final int rgb = row[x];
                final int luma = (299 * ((rgb >> 16) & 0xff) + 587 * ((rgb >> 8) & 0xff) + 114 * (rgb & 0xff)
                        + 500) / 1000;
                target[y * width + x] = (byte) luma;
            }
        }

        return gray;
    }

    static byte[] pixels(final BufferedImage gray) {
        if (gray.getType() != BufferedImage.TYPE_BYTE_GRAY) {
            throw new IllegalArgumentException("Expected a TYPE_BYTE_GRAY image");
        }

        return ((DataBufferByte) gray.getRaster().getDataBuffer()).getData();
    }

    static int value(final byte pixel) {
        return pixel & 0xff;
    }

    /**
     * Otsu's threshold: the gray value that best separates dark (ink) from light (paper) pixels. Pixels at or below it
     * are treated as ink.
     */
    static int otsuThreshold(final byte[] pixels) {
        final long[] histogram = new long[256];

        for (final byte pixel : pixels) {
            histogram[value(pixel)]++;
        }

        long sum = 0;
        for (int i = 0; i < 256; i++) {
            sum += i * histogram[i];
        }

        long backgroundSum = 0;
        long backgroundWeight = 0;
        double bestVariance = -1;
        int threshold = 127;

        for (int t = 0; t < 256; t++) {
            backgroundWeight += histogram[t];

            if (backgroundWeight == 0) {
                continue;
            }

            final long foregroundWeight = pixels.length - backgroundWeight;

            if (foregroundWeight == 0) {
                break;
            }

            backgroundSum += t * histogram[t];
            final double backgroundMean = backgroundSum / (double) backgroundWeight;
            final double foregroundMean = (sum - backgroundSum) / (double) foregroundWeight;
            final double difference = backgroundMean - foregroundMean;
            final double variance = (double) backgroundWeight * foregroundWeight * difference * difference;

            if (variance > bestVariance) {
                bestVariance = variance;
                threshold = t;
            }
        }

        return threshold;
    }

    /**
     * Applies an EXIF orientation (1–8), turning the stored pixels into the upright image the camera intended.
     */
    static BufferedImage orient(final BufferedImage gray, final int orientation) {
        final int w = gray.getWidth();
        final int h = gray.getHeight();

        final AffineTransform transform = switch (orientation) {
            case 2 -> new AffineTransform(-1, 0, 0, 1, w, 0);
            case 3 -> new AffineTransform(-1, 0, 0, -1, w, h);
            case 4 -> new AffineTransform(1, 0, 0, -1, 0, h);
            case 5 -> new AffineTransform(0, 1, 1, 0, 0, 0);
            case 6 -> new AffineTransform(0, 1, -1, 0, h, 0);
            case 7 -> new AffineTransform(0, -1, -1, 0, h, w);
            case 8 -> new AffineTransform(0, -1, 1, 0, 0, w);
            default -> null;
        };

        if (transform == null) {
            return gray;
        }

        final boolean swapped = orientation >= 5;
        final BufferedImage target = new BufferedImage(swapped ? h : w, swapped ? w : h,
                BufferedImage.TYPE_BYTE_GRAY);
        final Graphics2D graphics = target.createGraphics();

        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                    RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            graphics.drawImage(gray, transform, null);
        } finally {
            graphics.dispose();
        }

        return target;
    }

    static BufferedImage scale(final BufferedImage gray, final double factor) {
        final int width = Math.max(1, (int) Math.round(gray.getWidth() * factor));
        final int height = Math.max(1, (int) Math.round(gray.getHeight() * factor));
        final BufferedImage target = new BufferedImage(width, height, BufferedImage.TYPE_BYTE_GRAY);
        final Graphics2D graphics = target.createGraphics();

        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.drawImage(gray, 0, 0, width, height, null);
        } finally {
            graphics.dispose();
        }

        return target;
    }

    /**
     * Rotates clockwise by the specified angle around the center. The canvas grows to hold the whole rotated image,
     * and the uncovered corners are white.
     */
    static BufferedImage rotate(final BufferedImage gray, final double degrees) {
        final double radians = Math.toRadians(degrees);
        final double sin = Math.abs(Math.sin(radians));
        final double cos = Math.abs(Math.cos(radians));
        final int width = (int) Math.round(gray.getWidth() * cos + gray.getHeight() * sin);
        final int height = (int) Math.round(gray.getWidth() * sin + gray.getHeight() * cos);

        final BufferedImage target = new BufferedImage(width, height, BufferedImage.TYPE_BYTE_GRAY);
        final Graphics2D graphics = target.createGraphics();

        try {
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, width, height);
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);

            final AffineTransform transform = new AffineTransform();
            transform.translate(width / 2.0, height / 2.0);
            transform.rotate(radians);
            transform.translate(-gray.getWidth() / 2.0, -gray.getHeight() / 2.0);
            graphics.drawImage(gray, transform, null);
        } finally {
            graphics.dispose();
        }

        return target;
    }
}
