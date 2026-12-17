package io.github.hirannor.hexadocs.adapter.extraction.image;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Arrays;
import java.util.List;

/**
 * Synthetic test images: rendered text with a known content, and encoders for PNG, JPEG and EXIF orientation.
 */
final class TestImages {

    static final List<String> PARAGRAPH = List.of(
            "Notice of annual maintenance",
            "Dear residents, the heating system in the north building",
            "will be inspected on Tuesday, the fourth of November.",
            "Hot water will be unavailable between nine in the morning",
            "and three in the afternoon. Please make sure the radiator",
            "valves in your apartment are accessible to the technician.");

    private TestImages() {
    }

    static BufferedImage render(final List<String> lines, final Font font) {
        final BufferedImage probe = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);
        final Graphics2D probeGraphics = probe.createGraphics();
        probeGraphics.setFont(font);
        final FontMetrics metrics = probeGraphics.getFontMetrics();
        int textWidth = 0;
        for (final String line : lines) {
            textWidth = Math.max(textWidth, metrics.stringWidth(line));
        }
        probeGraphics.dispose();

        final int margin = Math.max(20, font.getSize() * 3);
        final int lineHeight = (int) (metrics.getHeight() * 1.25);
        final BufferedImage image = new BufferedImage(textWidth + 2 * margin, lines.size() * lineHeight + 2 * margin,
                BufferedImage.TYPE_INT_RGB);
        final Graphics2D graphics = image.createGraphics();
        graphics.setColor(Color.WHITE);
        graphics.fillRect(0, 0, image.getWidth(), image.getHeight());
        graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        graphics.setColor(new Color(20, 20, 20));
        graphics.setFont(font);
        for (int i = 0; i < lines.size(); i++) {
            graphics.drawString(lines.get(i), margin, margin + metrics.getAscent() + i * lineHeight);
        }
        graphics.dispose();
        return image;
    }

    static BufferedImage paragraph(final int fontSize) {
        return render(PARAGRAPH, new Font(Font.SANS_SERIF, Font.PLAIN, fontSize));
    }

    static byte[] png(final BufferedImage image) {
        try {
            final ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(image, "png", out);
            return out.toByteArray();
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static byte[] jpeg(final BufferedImage image, final float quality) {
        final ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        try {
            final ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(quality);
            final ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (MemoryCacheImageOutputStream stream = new MemoryCacheImageOutputStream(out)) {
                writer.setOutput(stream);
                writer.write(null, new IIOImage(image, null, null), param);
            }
            return out.toByteArray();
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            writer.dispose();
        }
    }

    /**
     * Inserts a minimal EXIF APP1 segment with one orientation entry right after the JPEG start-of-image marker.
     */
    static byte[] withExifOrientation(final byte[] jpeg, final int orientation, final boolean littleEndian) {
        final byte[] tiff = littleEndian
                ? new byte[]{'I', 'I', 42, 0, 8, 0, 0, 0, 1, 0, 0x12, 0x01, 3, 0, 1, 0, 0, 0,
                (byte) orientation, 0, 0, 0, 0, 0, 0, 0}
                : new byte[]{'M', 'M', 0, 42, 0, 0, 0, 8, 0, 1, 0x01, 0x12, 0, 3, 0, 0, 0, 1,
                0, (byte) orientation, 0, 0, 0, 0, 0, 0};
        final int length = 2 + 6 + tiff.length;

        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(0xff);
        out.write(0xd8);
        out.write(0xff);
        out.write(0xe1);
        out.write(length >> 8);
        out.write(length & 0xff);
        out.writeBytes(new byte[]{'E', 'x', 'i', 'f', 0, 0});
        out.writeBytes(tiff);
        out.write(jpeg, 2, jpeg.length - 2);
        return out.toByteArray();
    }

    static BufferedImage gray(final int width, final int height, final int value) {
        final BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_BYTE_GRAY);
        Arrays.fill(GrayImages.pixels(image), (byte) value);
        return image;
    }
}
