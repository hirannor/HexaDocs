# 📄 HexaDocs — Document Ingestion

How an uploaded document becomes searchable knowledge: upload and media type detection, text extraction and OCR, document classification, processing by document type (including structured receipt extraction), chunking and indexing.

[← Back to the README](../README.md)

## Contents

- [Pipeline overview](#pipeline-overview)
- [Upload](#upload)
- [Upload progress](#upload-progress)
- [Upload cleanup and orphan sweep](#upload-cleanup-and-orphan-sweep)
- [Text extraction](#text-extraction)
- [Image preprocessing](#image-preprocessing)
- [Document classification](#document-classification)
- [Processing by document type](#processing-by-document-type)
- [Receipt extraction](#receipt-extraction)
- [Chunking and indexing](#chunking-and-indexing)
- [Failure behaviour](#failure-behaviour)
- [Limitations](#limitations)

Settings for every step are in [Configuration](CONFIGURATION.md). Event delivery, transaction boundaries and recovery are in [Event Delivery](EVENT-DELIVERY.md).

## Pipeline overview

Every upload becomes a `Document` with one ingestion job. The **media type** selects how text is extracted, and the **document type** selects how the extracted text is processed. Each stage runs asynchronously and hands over to the next one with an event.

```text
Document Upload               ── detects the media type from the content (rejects unsupported files with 415),
                                 commits document + DocumentRegistered (outbox)
    ⇣
Ingestion Job Start           ── commits job + IngestionJobStarted (outbox)
    ⇣
Text Extraction               ── extractor selected by media type:
    ↓                            PDF: text layer, OCR fallback per page │ JPEG/PNG: preprocessing + OCR
Text Normalization            ── commits page texts + progress + DocumentTextExtracted (outbox)
    ⇣
Document Classification       ── chat model call outside any transaction, then commits
                                 document type (GENERAL | RECEIPT) + progress + DocumentClassified (outbox)
    ⇣
Processing by Document Type   ── strategy selected by the recorded document type:
                                 GENERAL → indexing below; RECEIPT → receipt branch:
    ⇣                              ReceiptProcessingRequested (outbox)
  Receipt Extraction (RECEIPT)  ── chat model call outside any transaction, then commits
    ⇣                              receipt rows + progress + ReceiptExtracted (outbox);
                                   then indexing below, or Job COMPLETED when RECEIPT_INDEXING_ENABLED=false
    ↓
Semantic Chunking
    ↓
Embedding Generation
    ↓
Document Indexing             ── commits DocumentVectorIndexed (outbox)
    ├── Vector Index (pgvector)
    └── Lexical Index (BM25, when the hybrid schema exists)
    ⇣
Job COMPLETED

⇣  event relayed from the outbox to RabbitMQ (publisher confirms) and consumed by the next stage
```

The event chain is `DocumentRegistered → IngestionJobStarted → DocumentTextExtracted | DocumentTextExtractionFailed → DocumentClassified | DocumentClassificationFailed → processing by document type (DocumentProcessingFailed) → [RECEIPT: ReceiptProcessingRequested → ReceiptExtracted | ReceiptExtractionFailed] → DocumentVectorIndexed | DocumentVectorIndexingFailed → job COMPLETED / FAILED`. Every one of these events goes through the transactional outbox ([routing](EVENT-DELIVERY.md#routing)).

## Upload

`POST /api/documents/upload` (multipart: `file`, `name`, `knowledgeBaseId`, `language`) stores the file and returns `202 Accepted` with the document id. The pipeline then runs asynchronously. The language (`English` or `Hungarian`) selects the sentence rules used for chunking. OCR always uses the configured Tesseract languages.

**Supported media types.** The media type is detected from the content (file signature, Apache Tika) and recorded on the document (`HEX_DOCUMENTS.MEDIA_TYPE`). The client `Content-Type` and the file name are ignored. Content that is empty, undetectable or not in `DOCUMENT_SUPPORTED_MEDIA_TYPES` (default PDF, JPEG and PNG) is rejected with HTTP 415 before any document, ingestion job or stored file is created. GIF, TIFF, WebP and other types are rejected. Files are stored with an extension that follows the recorded media type (`.pdf`, `.jpg`, `.png`).

**Size limit.** Uploads are limited to 50 MB per file and request (Spring multipart limit).

## Upload progress

The page polls `GET /api/documents/{documentId}/ingestion` and shows each uploaded document's state. The state is derived from the job's status and its current stage (`IngestionJobToStatusResponseMapper`), and labelled by `INGESTION_STEPS` in `workspace.js`:

| State | When | Label in the page |
|---|---|---|
| `QUEUED` | No job yet, a `PENDING` job, or a running job at `JOB_START` | Queued… |
| `EXTRACTING` | Running, stage `TEXT_EXTRACTION` | Extracting text… |
| `CLASSIFYING` | Running, stage `DOCUMENT_CLASSIFICATION` | Classifying document… |
| `INDEXING` | Running, stage `VECTOR_INDEXING`; for a receipt this includes receipt extraction | Indexing… |
| `COMPLETED` | Job completed | Ready to ask about |
| `FAILED` | Job failed; the job's error is shown | Failed |

The page also has two client-side states: `TIMEOUT` (polling gave up; use Refresh collections later) and `UNKNOWN` (the status could not be read).

## Upload cleanup and orphan sweep

If an upload fails and its transaction rolls back, the stored file is deleted immediately. A crash or an uncertain transaction outcome can still leave a file without a document, so a periodic sweep removes stored entries that have no `HEX_DOCUMENTS` row. Entries younger than the grace period are never removed, so the grace period must be longer than the longest upload transaction. The sweep only looks at UUID-named directories directly under the storage root and does not follow symbolic links. Settings: [Configuration](CONFIGURATION.md#upload-and-storage).

## Text extraction

The extraction stage selects a `TextExtractor` by the document's recorded media type (`TextExtractorSelection`). Every extractor declares its media types; startup fails if a type has two extractors. The registered extractors are logged at startup (`Text extractor registered | …`). A media type with no registered extractor fails the stage, and the job ends `FAILED` with `No text extractor registered for media type: …`.

| Media type | Extractor | Method |
|---|---|---|
| `application/pdf` | `HybridPdfTextExtractor` (`adapter.extraction: hybrid-pdf-text-extractor`) | Apache PDFBox text layer per page. A page with fewer than 50 alphanumeric characters or more than 2% replacement characters is rendered at 300 DPI and OCR-ed instead |
| `image/jpeg`, `image/png` | `OcrImageTextExtractor` (`adapter.image-extraction: ocr-image-text-extractor`) | One page per image, extraction method `OCR`. Transparency is flattened onto white, then the image is [preprocessed](#image-preprocessing) and OCR-ed |

OCR is one shared component: the `OcrEngine` interface (`infrastructure/ocr`) is implemented by the Tesseract adapter (`adapter.ocr: tesseract`), which owns the Tesseract configuration (languages, page segmentation mode 1 with orientation detection, LSTM engine) and serializes calls to its single instance. Extractors use the interface and never configure Tesseract themselves. Installing Tesseract and language data for a local run: [Development](DEVELOPMENT.md#tesseract-ocr-on-the-host).

The page texts are normalized and stored in `HEX_DOCUMENT_TEXTS` together with the job's progress and `DocumentTextExtracted`.

## Image preprocessing

Before OCR, a JPEG or PNG image is prepared by the image extraction adapter. PDF pages are not preprocessed, so PDF extraction is unchanged. The steps run in this order, and each can be switched off ([settings](CONFIGURATION.md#ocr-and-image-preprocessing)):

1. **Orientation:** the JPEG EXIF orientation is applied, so a photo taken sideways is recognized upright. Java's image decoder ignores it otherwise.
2. **Grayscale.**
3. **Background normalization:** the paper brightness is estimated per block and divided out, which flattens shadows, gradients and tinted paper. Thresholding is left to Tesseract.
4. **Upscaling:** the median height of the text components is estimated, and small text is upscaled (bicubic) to the target height, bounded by a maximum factor and a maximum pixel count.
5. **Deskewing:** the skew of the text lines is detected with a projection profile and corrected when it is at least 0.3°.

The steps and defaults were chosen by measuring OCR quality on synthetic degraded images. Contrast stretching, adaptive (Sauvola) binarization, sharpening and other page segmentation modes were measured too and rejected. The method, the results and the opt-in evaluation test are in [OCR Preprocessing](OCR-PREPROCESSING.md). Preprocessing a 12-megapixel photo takes about a second; the time and the effective resolution are logged at `DEBUG` (`Image preprocessed | …`). Tesseract's page segmentation mode 1 already turns images rotated by 90° or 180° upright.

## Document classification

Each ingested document is classified once, after text extraction, with one call to the chat provider (`SpringAiDocumentClassifier`, port `DocumentClassifier`). The model receives the leading `DOCUMENT_CLASSIFIER_MAX_INPUT_CHARACTERS` of the extracted text and must answer with exactly `RECEIPT` or `GENERAL`. Surrounding quotes, markdown, punctuation and `<think>` blocks are tolerated. Any other answer (an explanation, an unknown type, an empty response) is treated as uncertain, logged at `WARN` and recorded as `GENERAL`. If the model cannot be reached or returns an error, the job ends `FAILED` with that error.

The type is recorded on the document (`HEX_DOCUMENTS.DOCUMENT_TYPE`) in the same transaction as the job's progress and `DocumentClassified`. A late or duplicate result never overwrites a committed one ([transaction boundaries](EVENT-DELIVERY.md#transaction-boundaries)). Check it with read-only SQL:

```sql
SELECT NAME, MEDIA_TYPE, DOCUMENT_TYPE FROM HEX_DOCUMENTS ORDER BY CREATED_AT DESC;
```

Settings: [Configuration](CONFIGURATION.md#document-classification).

## Processing by document type

`DocumentProcessingService` reads the recorded document type and runs that type's `DocumentProcessingStrategy`. Every document type has exactly one strategy, checked at startup.

| Document type | Strategy |
|---|---|
| `GENERAL` | Chunks and indexes the document ([below](#chunking-and-indexing)) |
| `RECEIPT` | Publishes `ReceiptProcessingRequested`. The receipt context then runs [receipt extraction](#receipt-extraction), followed by indexing unless `RECEIPT_INDEXING_ENABLED=false` |

If the strategy cannot be selected or run (for example, the document no longer exists), `DocumentProcessingFailed` fails the job.

## Receipt extraction

A document classified as `RECEIPT` gets one more call to the chat provider (`SpringAiReceiptExtractor`, port `ReceiptExtractor`, Spring AI structured output). The model receives the receipt's extracted text and a JSON schema, and must copy the printed values:

- merchant name, purchase date and time, currency (ISO 4217)
- line items: description, quantity, unit price, discount, line total
- adjustments such as discounts or deposits, taxes, and the total

A value that is not printed is left empty; the model must not calculate. The output is parsed strictly: invalid JSON, an invalid date, time or currency code, a line item without a description, or a receipt with neither line items nor a total fails the job with that error. A receipt longer than `RECEIPT_EXTRACTOR_MAX_INPUT_CHARACTERS` fails rather than being cut.

The receipt is stored in `HEX_RECEIPTS` with its line item, adjustment and tax tables (Liquibase `011-create-receipts.xml`), together with the job's progress and `ReceiptExtracted`. A receipt's job completes only after its structured data is stored. Then the receipt is indexed for chat, or, with `RECEIPT_INDEXING_ENABLED=false`, the job completes without indexing. Check the values with read-only SQL:

```sql
SELECT r.MERCHANT_NAME, r.PURCHASE_DATE, r.CURRENCY_CODE, r.TOTAL_AMOUNT,
       i.LINE_NUMBER, i.DESCRIPTION, i.QUANTITY, i.UNIT_PRICE, i.DISCOUNT_AMOUNT, i.LINE_TOTAL
FROM HEX_RECEIPTS r LEFT JOIN HEX_RECEIPT_LINE_ITEMS i ON i.RECEIPT_ID = r.RECEIPT_ID
ORDER BY r.CREATED_AT DESC, i.LINE_NUMBER;
```

Settings: [Configuration](CONFIGURATION.md#receipt-extraction).

> **Planned:** normalization, categorization, validation, duplicate detection and manual review of receipt data, and further document types, are on the [roadmap](ROADMAP.md) and not implemented.

## Chunking and indexing

- **Chunking** (`adapter.chunking: nlp`): the page texts are split into paragraphs and sentences with ICU4J, using the document's language, and packed into chunks of at most 250 tokens with 40 tokens of overlap (token counts from JTokkit).
- **Embedding:** every chunk is embedded with the configured embedding provider and model, prefixed with `EMBEDDING_DOCUMENT_PREFIX`. Chunks are embedded and stored in batches of 20.
- **Vector index:** chunks are stored in `vector_store` (pgvector, HNSW index, cosine distance) with metadata such as `documentId`, `knowledgeBaseId`, `pageNumber` and `chunkOrder`, so every search is scoped to one knowledge base.
- **Lexical index:** with the `hybrid` Liquibase context, a ParadeDB BM25 index over `lexical_content` is maintained on the same table ([hybrid retrieval](RETRIEVAL-AND-CHAT.md#hybrid-retrieval-prerequisites)).
- **Idempotency:** vector ids are deterministic, so re-indexing replaces a document's vectors and removes obsolete chunks.

The indexing result is recorded with `DocumentVectorIndexed`, and the job completes.

## Failure behaviour

- A failing stage never throws past its boundary. It commits a `…Failed` event, and the job ends `FAILED` with a meaningful error, including document classification and receipt extraction when the chat model cannot be reached.
- A job that stops making progress, for example because its next event was dead-lettered, is re-driven by stall recovery and fails with `Ingestion stalled at stage <stage> after <n> recovery attempts` if it still makes no progress ([stalled job recovery](EVENT-DELIVERY.md#stalled-job-recovery)).
- Redelivered events never create a second job per document, re-run a finished job or change its final status.

## Limitations

- Supported uploads are PDF, JPEG and PNG. Images are OCR-ed as one page after preprocessing. Blurred photos, skew beyond the deskew limit, perspective distortion, light text on a dark background and complex layouts (for example right-aligned price columns that Tesseract reads as a separate block) are still recognized poorly. An image with no recognizable text fails with `No text could be recognized in the image`. Images larger than 50 million pixels, CMYK JPEGs and other files the Java image decoder cannot read fail with `Image could not be read`. Multi-image documents and other image formats (TIFF, HEIC, WebP) are not supported.
- OCR accuracy depends on document quality and the installed language data. Complex tables, mathematical expressions and document layouts may not be extracted perfectly.
- Document classification knows only `GENERAL` and `RECEIPT`, sees only the leading `DOCUMENT_CLASSIFIER_MAX_INPUT_CHARACTERS` of the text, and can misclassify. The type is not shown in the UI or editable. Every ingestion needs the chat model: when it is unreachable, the job fails.
- Receipt extraction copies what the OCR text and the model give; OCR errors and model mistakes end up in the stored values. Values are not validated or cross-checked against the total, products are not normalized or categorized, duplicate receipts are not detected, and the stored data cannot be reviewed or corrected. Extraction counts towards the stall threshold, and the upload progress shows `Indexing…` while it runs. With `RECEIPT_INDEXING_ENABLED=false` a receipt is not searchable in chat.
- Changing the embedding model requires re-indexing, and changing its dimensions also a `vector_store` schema change ([Configuration](CONFIGURATION.md#openai-chat-and-embeddings)).
