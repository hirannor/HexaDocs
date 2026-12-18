# 🖼️ HexaDocs — OCR Image Preprocessing

JPEG and PNG uploads are preprocessed before OCR (issue #10). This page records how the steps were chosen, what they measured, and how to rerun the measurement. The steps are described in [Ingestion](INGESTION.md#image-preprocessing), and their settings in [Configuration](CONFIGURATION.md#ocr-and-image-preprocessing).

[← Back to the README](../README.md)

## Contents

- [Chosen pipeline](#chosen-pipeline)
- [Method](#method)
- [Results](#results)
- [Cost](#cost)
- [Rerunning the measurement](#rerunning-the-measurement)
- [Numeric field investigation](#numeric-field-investigation)

PDF pages are not preprocessed: the PDF OCR fallback and its characterization tests are unchanged.

## Chosen pipeline

| Order | Step | Default | Why |
|---|---|---|---|
| 1 | JPEG EXIF orientation | on | Java's decoder ignores EXIF. Tesseract's orientation detection (page segmentation mode 1) usually compensates, but reports weak margins on noisy photos; the EXIF tag is exact and cheap. |
| 2 | Grayscale | on (with any step) | Input for the following steps; neutral on its own. |
| 3 | Background normalization | on | The largest single gain: shadows and gradients defeat Tesseract's global threshold. |
| 4 | Upscaling to a 24 px median text height | on, at most ×4 and 30 MP | Fixes low-resolution images (25% scale: word recall 0.03–0.54 → 0.87–0.92). |
| 5 | Deskewing (projection profile, ±15°) | on | Tesseract tolerates about 3°; at 8° recognition collapses (word recall 0.15–0.75 → 0.78–1.00). |

Thresholding stays inside Tesseract (Otsu on the normalized image).

### Rejected candidates

| Candidate | Result |
|---|---|
| Contrast stretching (1st–99th percentile) | No measurable effect after background normalization (mean recall 0.883 vs 0.884). On its own it hurt the phone sample. |
| Sauvola adaptive binarization | Worse on noisy and phone-like images (receipt-noisy recall 0.88 → 0.15, receipt-phone 0.73 → 0.13). |
| Unsharp masking | Worse overall (mean recall 0.883 → 0.857), and made the phone samples worse. |
| Page segmentation modes 3, 4 and 6 instead of 1 | Mean recall 0.79, 0.73 and 0.77 with preprocessing, against 0.86 for mode 1 (first run, two documents). Mode 1 also turns 90° and 180° rotations upright, so no separate orientation detection is needed. |
| Target text height 20 or 30 instead of 24 | Within noise (mean recall 0.886, 0.883, 0.881). 24 is the middle value; it leaves the clean samples untouched. |

## Method

- **Documents:** two texts with a known ground truth, a 15-line receipt with a right-aligned price column and a 10-line letter, each rendered in two fonts (monospaced and sans-serif receipt, serif and sans-serif letter). All content is synthetic.
- **Degradations (14 per document, 56 samples):** clean PNG, clean JPEG, 33% and 25% resolution, low contrast (gray 110–170), shadow gradient, 3° and 8° skew, 90° and 180° pixel rotation, a sideways JPEG with EXIF orientation 6, Gaussian noise with heavy JPEG compression, 5×5 blur, and a combined "phone photo" (40% scale, 2° skew, tinted paper, shadow, noise, JPEG quality 0.6).
- **OCR:** Tesseract 5.5 through Tess4J 5.22, language `eng`, LSTM engine, page segmentation mode 1, the production settings apart from the language (the host had no `hun` data).
- **Scores:**
  - **CER:** edit distance over the expected length, with whitespace collapsed, capped at 1.
  - **Word recall:** the share of expected words found, order-insensitive.

  Word recall is the main signal: it is what retrieval depends on, and CER penalizes the reading order Tesseract picks for multi-column layouts.
- **Baseline:** the behaviour from issue #9, the decoded image flattened onto white and recognized as is.

## Results

Measured with `OcrPreprocessingEvaluationTest` on the final implementation (Windows, Tess4J bundled Tesseract 5.5, `eng`).

| | CER | Word recall |
|---|---:|---:|
| Baseline | 0.221 | 0.747 |
| Preprocessed | **0.114** | **0.884** |

Word recall, baseline → preprocessed:

| Degradation | receipt-mono | letter-serif | receipt-sans | letter-sans |
|---|---|---|---|---|
| clean | 0.80 → 0.80 | 1.00 → 1.00 | 0.95 → 0.95 | 1.00 → 1.00 |
| clean-jpeg | 0.80 → 0.80 | 1.00 → 1.00 | 0.95 → 0.95 | 1.00 → 1.00 |
| lowres33 | 0.83 → 0.78 | 0.88 → 1.00 | 0.85 → 0.93 | 0.86 → 1.00 |
| lowres25 | 0.52 → 0.92 | 0.54 → 0.90 | 0.40 → 0.87 | 0.03 → 0.92 |
| lowcontrast | 0.77 → 0.78 | 0.99 → 1.00 | 0.93 → 0.95 | 1.00 → 1.00 |
| shadow | 0.62 → 0.78 | 0.62 → 1.00 | 0.67 → 0.95 | 0.66 → 1.00 |
| skew3 | 0.93 → 0.78 | 0.99 → 1.00 | 0.92 → 0.95 | 0.98 → 1.00 |
| skew8 | 0.15 → 0.78 | 0.22 → 1.00 | 0.75 → 0.95 | 0.45 → 1.00 |
| rot90 | 0.95 → 0.95 | 1.00 → 1.00 | 0.95 → 0.95 | 0.98 → 1.00 |
| rot180 | 0.77 → 0.78 | 1.00 → 1.00 | 0.95 → 0.95 | 1.00 → 1.00 |
| exif6 | 0.95 → 0.78 | 1.00 → 1.00 | 0.95 → 0.95 | 1.00 → 1.00 |
| noisy | 0.92 → 0.83 | 0.94 → 0.99 | 0.90 → 0.93 | 1.00 → 1.00 |
| blur | 0.78 → 0.75 | 0.08 → 0.08 | 0.33 → 0.30 | 0.17 → 0.03 |
| phone | 0.40 → 0.72 | 0.24 → 0.94 | 0.28 → 0.88 | 0.24 → 0.93 |

### Reading the results

- **Clean samples are not degraded:** all eight are identical with and without preprocessing. A clean image with large enough text passes through unscaled, and normalization keeps white paper white.
- **Monospaced receipt:** Tesseract splits the right-aligned price column into a separate block and misreads its integer digits. The upright, clean receipt itself scores 0.80, so every receipt-mono sample that preprocessing turns upright and sharp converges to about 0.78–0.80. Some degraded variants scored higher in the baseline only because rotation, small size or noise happened to change the segmentation. This is a layout problem, not an image-quality one. Structured receipt extraction (roadmap Phase 3) needs a layout-aware approach.
- **Blur is not recovered:** heavy blur stays unreadable with or without preprocessing, and the letter-sans blur sample is slightly worse. ML-based enhancement is out of scope.
- **Not covered by the samples:** perspective distortion, curved paper, light text on dark backgrounds, and real camera noise. The text-height estimate and the deskew step skip images that are mostly dark.

## Cost

Preprocessing a 12-megapixel (4000×3000) photo takes about 0.85 s on a desktop CPU. Upscaling is capped at 30 megapixels, and the larger image also makes OCR slower. `Image preprocessed | … | millis=…` is logged at `DEBUG`.

## Rerunning the measurement

The evaluation is an opt-in test and is skipped by `mvnw verify` and CI. It needs Tesseract language data in `TESSDATA_PREFIX`:

```bash
./mvnw test -Dtest=OcrPreprocessingEvaluationTest -Dhexadocs.ocr-evaluation=true
# optional: -Dhexadocs.ocr-evaluation.language=eng+hun
```

It writes the per-sample table to `target/ocr-evaluation/report.md` and the generated samples next to it. It fails if any clean sample loses more than 0.02 word recall, or if mean word recall does not improve by more than 0.05 over the baseline.

## Numeric field investigation

The [receipt suite](RAG-EVALUATION.md#baseline-results) found digit and separator errors in the OCR text of `receipt_2.png` and `receipt_3.png` ([#70](https://github.com/hirannor/HexaDocs/issues/70)). They were reproduced outside the application with the production preprocessing and the language data of the Docker image (`eng+hun` from the Ubuntu `tesseract-ocr-*` packages, which are the `tessdata_fast` models). Every error recorded in the issue was reproduced. The score was the number of 12 printed values per receipt (money amounts, dates, times, numbers) found exactly in the OCR text.

**Decision:** the OCR configuration stays unchanged. No variant improved both receipts, and the samples use fonts that do not represent the target documents (Hungarian receipts in HUF and European receipts in EUR). Further tuning waits for representative samples.

### Findings

| Error | Cause |
|---|---|
| `2:34:17` read as `2:30:17` (receipt 2) | Unresolved. The `4` is printed clearly. The error appears only at upscaling targets 22 and 24 (the default), not without upscaling, at other targets, or with `tessdata_best`. The fast model is unstable on this font; no single setting causes it. |
| `.` read as `,` or dropped, spaces inserted (receipt 2) | The font: its period is a tall diamond of about 2×4 pixels, close to its comma. Every tested variant misreads it, both models included. No generic OCR setting fixes it. The extraction and chat models repaired the values from context in the evaluation run. |
| `0` read as `@` (receipt 3) | A slashed zero. The fast model confuses it with `@` at the default upscaling. `tessdata_best` reads it correctly at every tested target. |

### Measured variants

Printed values found, receipt 2 / receipt 3 (12 each):

| Variant | Receipt 2 | Receipt 3 |
|---|---|---|
| Production (`eng+hun`, mode 1, target 24) | 6 | 9 |
| No upscaling (target 0) | 7 | 11 |
| Upscaling targets 21–72, 17 values | 4–10 | 7–12, the failing values change with the target |
| Language `eng` only | 7 | 9 |
| Page segmentation modes 3, 4, 6, 11 | 4–8 | 9 |
| Tesseract `thresholding_method` 1 / 2 | 8 / 7 | 11 / 9 |
| `user_defined_dpi` 300 / 400 | 6 | 9 |
| `tessdata_best` `eng+hun`, targets 0–36, 7 values | 4–6 | 12 |

- `tessdata_best` adds errors on receipt 2: it reads every period as a comma and inserts a digit into the total (`$1,725,772`).
- The scores move with the upscaling target without a trend. Changing the target would fix these samples and break others, so it is not a generic fix.
- The synthetic evaluation (`OcrPreprocessingEvaluationTest`) with `eng+hun`: baseline CER 0.217 and word recall 0.759, preprocessed 0.115 and 0.888, in line with the `eng` results above.

### Not measured

- `tessdata_best` on the synthetic evaluation, on the PDF OCR fallback (R01–R07), and its OCR time and image size. The run was stopped.
- Receipts 1, 4 and 5 with `tessdata_best`. With the production configuration, they had no errors in purchase fields.
- Real Hungarian and European receipts, where a comma is often the printed decimal separator. Whether the sample fonts are atypical for them is unconfirmed.

`tessdata_best` is the first candidate to measure once representative samples exist. A switch would change the Dockerfile (the Ubuntu packages ship the fast models) and affect the PDF OCR fallback, so it needs the full regression.
