package io.github.hirannor.hexadocs.adapter.extraction.image;

import io.github.hirannor.hexadocs.application.document.port.extraction.ExtractedPage;
import io.github.hirannor.hexadocs.infrastructure.ocr.OcrEngine;
import net.sourceforge.tess4j.Tesseract;
import net.sourceforge.tess4j.TesseractException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.ConvolveOp;
import java.awt.image.Kernel;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Measures how image preprocessing changes OCR quality with a real Tesseract installation (issue #10). Synthetic
 * documents with a known text are rendered, degraded (low resolution, low contrast, shadow, skew, rotation, EXIF
 * orientation, noise, blur, a combined phone photo) and recognized through {@link OcrImageTextExtractor}, once with
 * preprocessing disabled (the baseline) and once with the default settings. The scores are the character error rate
 * (CER, edit distance over the expected length, whitespace collapsed) and word recall (share of expected words found,
 * order-insensitive).
 * <p>
 * Opt-in, skipped by {@code mvnw verify}: it needs Tesseract language data in {@code TESSDATA_PREFIX} and takes a few
 * minutes. Run it with
 * {@code mvnw test -Dtest=OcrPreprocessingEvaluationTest -Dhexadocs.ocr-evaluation=true}, optionally with
 * {@code -Dhexadocs.ocr-evaluation.language=eng+hun}. The report is written to
 * {@code target/ocr-evaluation/report.md}, the samples next to it.
 */
@EnabledIfSystemProperty(named = "hexadocs.ocr-evaluation", matches = "true")
class OcrPreprocessingEvaluationTest {

    private static final Path OUTPUT = Path.of("target", "ocr-evaluation");

    private static final String RECEIPT = """
            GREENLEAF MARKET
            12 Station Road, Springfield
            Receipt No 004521   2026-03-14 17:42
            Organic milk 1L          2 x 1.49     2.98
            Wholegrain bread                      2.35
            Free range eggs 12                    3.89
            Cheddar cheese 400g                   4.75
            Bananas 1.2 kg                        1.56
            Olive oil extra virgin                7.99
            Paper towels                          3.20
            SUBTOTAL                             26.72
            VAT 20%                               4.45
            TOTAL                                26.72
            Card payment VISA ****4821           26.72
            Thank you for shopping with us
            """;

    private static final String LETTER = """
            Notice of annual maintenance
            Dear residents, the heating system in the north building
            will be inspected on Tuesday, the fourth of November.
            Hot water will be unavailable between nine in the morning
            and three in the afternoon. Please make sure the radiator
            valves in your apartment are accessible to the technician.
            If you have questions about the schedule, contact the
            building office by phone or leave a note at the reception.
            We apologise for the inconvenience and thank you for
            your patience during the maintenance work.
            """;

    private static final ImagePreprocessingProperties BASELINE =
            new ImagePreprocessingProperties(false, true, true, 24, 4.0, 30_000_000L, 15);
    private static final ImagePreprocessingProperties DEFAULTS =
            new ImagePreprocessingProperties(true, true, true, 24, 4.0, 30_000_000L, 15);

    private record Document(String name, String text, Font font) {
    }

    private record Score(double cer, double recall) {
    }

    @Test
    void preprocessingImprovesDegradedImagesWithoutDegradingCleanOnes() throws IOException {
        Files.createDirectories(OUTPUT);
        final OcrEngine ocr = tesseract(System.getProperty("hexadocs.ocr-evaluation.language", "eng"));
        final OcrImageTextExtractor baseline = new OcrImageTextExtractor(ocr, new ImagePreprocessor(BASELINE));
        final OcrImageTextExtractor preprocessed = new OcrImageTextExtractor(ocr, new ImagePreprocessor(DEFAULTS));

        final List<Document> documents = List.of(
                new Document("receipt-mono", RECEIPT, new Font(Font.MONOSPACED, Font.PLAIN, 40)),
                new Document("letter-serif", LETTER, new Font(Font.SERIF, Font.PLAIN, 38)),
                new Document("receipt-sans", RECEIPT, new Font(Font.SANS_SERIF, Font.PLAIN, 36)),
                new Document("letter-sans", LETTER, new Font(Font.SANS_SERIF, Font.PLAIN, 34)));

        final StringBuilder report = new StringBuilder("""
                | Sample | Baseline CER | Baseline recall | Preprocessed CER | Preprocessed recall |
                |---|---:|---:|---:|---:|
                """);
        final List<Score> baselineScores = new ArrayList<>();
        final List<Score> preprocessedScores = new ArrayList<>();

        for (final Document document : documents) {
            final BufferedImage clean = TestImages.render(document.text().strip().lines().toList(), document.font());

            for (final Map.Entry<String, Function<BufferedImage, byte[]>> degradation : degradations().entrySet()) {
                final String name = document.name() + "-" + degradation.getKey();
                final byte[] file = degradation.getValue().apply(clean);
                Files.write(OUTPUT.resolve(name + (isJpeg(file) ? ".jpg" : ".png")), file);

                final Score before = score(baseline, file, document.text());
                final Score after = score(preprocessed, file, document.text());
                baselineScores.add(before);
                preprocessedScores.add(after);
                report.append(String.format(Locale.ROOT, "| %s | %.3f | %.3f | %.3f | %.3f |%n", name, before.cer(),
                        before.recall(), after.cer(), after.recall()));

                if (degradation.getKey().startsWith("clean")) {
                    assertThat(after.recall()).as("clean sample %s must not degrade", name)
                            .isGreaterThanOrEqualTo(before.recall() - 0.02);
                }
            }
        }

        final Score baselineMean = mean(baselineScores);
        final Score preprocessedMean = mean(preprocessedScores);
        report.append(String.format(Locale.ROOT, "| **Mean** | **%.3f** | **%.3f** | **%.3f** | **%.3f** |%n",
                baselineMean.cer(), baselineMean.recall(), preprocessedMean.cer(), preprocessedMean.recall()));
        Files.writeString(OUTPUT.resolve("report.md"), report);
        System.out.println(report);

        assertThat(preprocessedMean.recall()).isGreaterThan(baselineMean.recall() + 0.05);
        assertThat(preprocessedMean.cer()).isLessThan(baselineMean.cer());
    }

    private static OcrEngine tesseract(final String language) {
        final Tesseract tesseract = new Tesseract();
        tesseract.setDatapath(System.getenv("TESSDATA_PREFIX"));
        tesseract.setLanguage(language);
        tesseract.setOcrEngineMode(1);
        tesseract.setPageSegMode(1);

        return image -> {
            try {
                return tesseract.doOCR(image);
            } catch (final TesseractException e) {
                throw new IllegalStateException("OCR failed", e);
            }
        };
    }

    private static Score score(final OcrImageTextExtractor extractor, final byte[] file, final String expected) {
        String text;

        try {
            text = extractor.extract(file).stream().map(ExtractedPage::text).reduce("", String::concat);
        } catch (final IllegalStateException e) {
            text = "";
        }

        return new Score(Math.min(1.0, characterErrorRate(text, expected)), wordRecall(text, expected));
    }

    private static Score mean(final List<Score> scores) {
        return new Score(scores.stream().mapToDouble(Score::cer).average().orElse(0),
                scores.stream().mapToDouble(Score::recall).average().orElse(0));
    }

    // ------------------------------------------------------------------ degradations

    private static Map<String, Function<BufferedImage, byte[]>> degradations() {
        final Map<String, Function<BufferedImage, byte[]>> degradations = new LinkedHashMap<>();
        degradations.put("clean", TestImages::png);
        degradations.put("clean-jpeg", image -> TestImages.jpeg(image, 0.9f));
        degradations.put("lowres33", image -> TestImages.png(scale(image, 0.33)));
        degradations.put("lowres25", image -> TestImages.jpeg(scale(image, 0.25), 0.85f));
        degradations.put("lowcontrast", image -> TestImages.png(contrast(scale(image, 0.6), 110, 170)));
        degradations.put("shadow", image -> TestImages.jpeg(shadow(scale(image, 0.6), 0.30), 0.85f));
        degradations.put("skew3", image -> TestImages.png(rotate(scale(image, 0.6), 3)));
        degradations.put("skew8", image -> TestImages.png(rotate(scale(image, 0.6), -8)));
        degradations.put("rot90", image -> TestImages.png(rotate(scale(image, 0.6), 90)));
        degradations.put("rot180", image -> TestImages.png(rotate(scale(image, 0.6), 180)));
        degradations.put("exif6", image -> TestImages.withExifOrientation(
                TestImages.jpeg(rotate(scale(image, 0.6), -90), 0.85f), 6, false));
        degradations.put("noisy", image -> TestImages.jpeg(noise(scale(image, 0.5), 28, 7), 0.4f));
        degradations.put("blur", image -> TestImages.png(blur(scale(image, 0.45))));
        degradations.put("phone", image -> TestImages.jpeg(
                noise(shadow(tint(rotate(scale(image, 0.4), 2)), 0.45), 12, 11), 0.6f));
        return degradations;
    }

    private static BufferedImage scale(final BufferedImage source, final double factor) {
        final int width = (int) Math.round(source.getWidth() * factor);
        final int height = (int) Math.round(source.getHeight() * factor);
        final BufferedImage target = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        final Graphics2D graphics = target.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        graphics.drawImage(source.getScaledInstance(width, height, Image.SCALE_AREA_AVERAGING), 0, 0, null);
        graphics.dispose();
        return target;
    }

    private static BufferedImage rotate(final BufferedImage source, final double degrees) {
        final BufferedImage rotated = GrayImages.rotate(GrayImages.toGray(source), degrees);
        final BufferedImage rgb = new BufferedImage(rotated.getWidth(), rotated.getHeight(),
                BufferedImage.TYPE_INT_RGB);
        final byte[] pixels = GrayImages.pixels(rotated);
        for (int i = 0; i < pixels.length; i++) {
            final int value = GrayImages.value(pixels[i]);
            rgb.setRGB(i % rotated.getWidth(), i / rotated.getWidth(), (value << 16) | (value << 8) | value);
        }
        return rgb;
    }

    private static BufferedImage contrast(final BufferedImage source, final int ink, final int paper) {
        return map(source, (x, y, rgb) -> {
            final int value = ink + (paper - ink) * (rgb & 0xff) / 255;
            return (value << 16) | (value << 8) | value;
        });
    }

    private static BufferedImage shadow(final BufferedImage source, final double darkest) {
        final int width = source.getWidth();
        final int height = source.getHeight();
        return map(source, (x, y, rgb) -> {
            final double light = 1.0 - (1.0 - darkest) * (0.65 * x / width + 0.35 * y / height);
            return channels(rgb, channel -> (int) (channel * light));
        });
    }

    private static BufferedImage tint(final BufferedImage source) {
        return map(source, (x, y, rgb) -> {
            final int value = rgb & 0xff;
            return (Math.min(255, value * 245 / 255 + 5) << 16) | ((value * 232 / 255 + 5) << 8)
                    | (value * 205 / 255 + 5);
        });
    }

    private static BufferedImage noise(final BufferedImage source, final double sigma, final long seed) {
        final Random random = new Random(seed);
        return map(source, (x, y, rgb) -> {
            final int noise = (int) Math.round(random.nextGaussian() * sigma);
            return channels(rgb, channel -> Math.max(0, Math.min(255, channel + noise)));
        });
    }

    private static BufferedImage blur(final BufferedImage source) {
        final float[] kernel = new float[25];
        Arrays.fill(kernel, 1f / 25);
        return new ConvolveOp(new Kernel(5, 5, kernel), ConvolveOp.EDGE_NO_OP, null).filter(source, null);
    }

    private interface PixelMapping {
        int apply(int x, int y, int rgb);
    }

    private static BufferedImage map(final BufferedImage source, final PixelMapping mapping) {
        final BufferedImage target = new BufferedImage(source.getWidth(), source.getHeight(),
                BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < source.getHeight(); y++) {
            for (int x = 0; x < source.getWidth(); x++) {
                target.setRGB(x, y, mapping.apply(x, y, source.getRGB(x, y)) & 0xffffff);
            }
        }
        return target;
    }

    private static int channels(final int rgb, final java.util.function.IntUnaryOperator operator) {
        return (operator.applyAsInt((rgb >> 16) & 0xff) << 16) | (operator.applyAsInt((rgb >> 8) & 0xff) << 8)
                | operator.applyAsInt(rgb & 0xff);
    }

    private static boolean isJpeg(final byte[] file) {
        return file.length > 2 && (file[0] & 0xff) == 0xff && (file[1] & 0xff) == 0xd8;
    }

    // ------------------------------------------------------------------ metrics

    private static String normalize(final String text) {
        return text.replaceAll("\\s+", " ").trim();
    }

    private static double characterErrorRate(final String recognized, final String expected) {
        final String actual = normalize(recognized);
        final String target = normalize(expected);
        int[] previous = new int[target.length() + 1];
        int[] current = new int[target.length() + 1];
        for (int j = 0; j <= target.length(); j++) {
            previous[j] = j;
        }
        for (int i = 1; i <= actual.length(); i++) {
            current[0] = i;
            for (int j = 1; j <= target.length(); j++) {
                final int substitution = actual.charAt(i - 1) == target.charAt(j - 1) ? 0 : 1;
                current[j] = Math.min(Math.min(current[j - 1] + 1, previous[j] + 1),
                        previous[j - 1] + substitution);
            }
            final int[] swap = previous;
            previous = current;
            current = swap;
        }
        return previous[target.length()] / (double) target.length();
    }

    private static double wordRecall(final String recognized, final String expected) {
        final Map<String, Integer> available = new HashMap<>();
        for (final String word : normalize(recognized).split(" ")) {
            available.merge(word, 1, Integer::sum);
        }
        final String[] wanted = normalize(expected).split(" ");
        int found = 0;
        for (final String word : wanted) {
            final Integer count = available.get(word);
            if (count != null && count > 0) {
                found++;
                available.put(word, count - 1);
            }
        }
        return found / (double) wanted.length;
    }
}
