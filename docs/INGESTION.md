# 📄 HexaDocs — Document Ingestion

How an uploaded document becomes searchable knowledge: upload and media type detection, text extraction and OCR, document classification, processing by document type (including structured receipt extraction and product normalization), review and correction of extracted receipts, chunking and indexing.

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
- [Receipt validation](#receipt-validation)
- [Receipt duplicate detection](#receipt-duplicate-detection)
- [Product normalization and categorization](#product-normalization-and-categorization)
- [Receipt review and correction](#receipt-review-and-correction)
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
  Receipt Extraction (RECEIPT)  ── chat model calls outside any transaction (extraction, then product
    ⇣                              normalization for names without a mapping), then commits new product mappings +
                                   receipt rows + validation status and findings + progress + ReceiptExtracted (outbox);
                                   then indexing below, or Job COMPLETED without indexing for a CONFIRMED
                                   duplicate or when RECEIPT_INDEXING_ENABLED=false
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
| `RECEIPT` | Publishes `ReceiptProcessingRequested`. The receipt context then runs [receipt extraction](#receipt-extraction), followed by indexing unless the receipt is a `CONFIRMED` [duplicate](#receipt-duplicate-detection) or `RECEIPT_INDEXING_ENABLED=false` |

If the strategy cannot be selected or run (for example, the document no longer exists), `DocumentProcessingFailed` fails the job.

## Receipt extraction

A document classified as `RECEIPT` gets one more call to the chat provider (`SpringAiReceiptExtractor`, port `ReceiptExtractor`, Spring AI structured output). The model receives the receipt's extracted text and a JSON schema, and must copy the printed values:

- merchant name, purchase date and time, currency (ISO 4217)
- line items: description, quantity, unit price, discount, line total
- adjustments such as discounts or deposits, taxes, and the total

A value that is not printed is left empty; the model must not calculate. The prompt tells the model that a document title or payment label (`CASH RECEIPT`, `NYUGTA`, `CARD PAYMENT`) is not a merchant name, so without a printed seller name the merchant stays empty.

The purchase date is checked against the receipt text without a model call (`PurchaseDateOrderCheck`). If its printed form is a numeric date with the year last that can be read both ways (`06/10/2026`: both numbers 1–12 and different), another numeric date on the receipt with the same separator and a number above 12 in the day or month position decides the order (`25/10/2027` means day first). Without such a date, or with dates that contradict each other, the purchase date stays empty, and [validation](#receipt-validation) reports `MISSING_PURCHASE_DATE`. Currency, language and merchant never decide the order. A date printed with the year first (`2026.06.10.`), with a month name (`2026. június 10.`), with a day above 12 (`14/06/2026`), or whose printed form isn't found in the text (for example because of an OCR error) is kept as the model read it.

The output is parsed strictly: invalid JSON, an invalid date, time or currency code, a line item without a description, or a receipt with neither line items nor a total fails the job with that error. A receipt longer than `RECEIPT_EXTRACTOR_MAX_INPUT_CHARACTERS` fails rather than being cut.

The receipt is stored in `HEX_RECEIPTS` with its line item, adjustment and tax tables (Liquibase `011-create-receipts.xml`), together with its [validation](#receipt-validation), its [duplicate status](#receipt-duplicate-detection), its line items' [products and categories](#product-normalization-and-categorization), the job's progress and `ReceiptExtracted`. A person can later [review and correct](#receipt-review-and-correction) it. A receipt's job completes only after its structured data is stored. Then the receipt is indexed for chat. The job completes without indexing when the receipt is a `CONFIRMED` [duplicate](#receipt-duplicate-detection), and for every receipt with `RECEIPT_INDEXING_ENABLED=false`. Check the values with read-only SQL:

```sql
SELECT r.MERCHANT_NAME, r.PURCHASE_DATE, r.CURRENCY_CODE, r.TOTAL_AMOUNT,
       i.LINE_NUMBER, i.DESCRIPTION, i.QUANTITY, i.UNIT_PRICE, i.DISCOUNT_AMOUNT, i.LINE_TOTAL
FROM HEX_RECEIPTS r LEFT JOIN HEX_RECEIPT_LINE_ITEMS i ON i.RECEIPT_ID = r.RECEIPT_ID
ORDER BY r.CREATED_AT DESC, i.LINE_NUMBER;
```

Settings: [Configuration](CONFIGURATION.md#receipt-extraction).

> **Planned:** further document types are on the [roadmap](ROADMAP.md) and not implemented.

## Receipt validation

Every receipt is validated once, right after extraction and before it is stored, with deterministic rules and exact decimal arithmetic (domain class `ReceiptValidator`, no model call). The outcome is written in the same transaction as the receipt rows, the job's progress and `ReceiptExtracted`:

- `HEX_RECEIPTS.VALIDATION_STATUS` is `VALID` (every rule passed) or `NEEDS_REVIEW` (at least one finding). `PENDING` means never validated: a new receipt has it only in memory, before validation runs. That is the absence of validation, not a detected inconsistency.
- Each finding is a row in `HEX_RECEIPT_VALIDATION_FINDINGS` (Liquibase `012-create-receipt-validation-findings.xml`) with a code, the line item it is about (empty for the receipt as a whole) and a message that names the figures.

Findings never fail the ingestion job. A receipt that needs review is stored as extracted, is indexed unless `RECEIPT_INDEXING_ENABLED=false`, and its job completes. Validation never changes a value, never fills a missing one and never treats a missing amount as zero. A line discount that is not printed counts as no discount.

| Rule | Finding code |
|---|---|
| Merchant (not blank), purchase date, currency and total are present (a date whose day and month order is open is [extracted as empty](#receipt-extraction)) | `MISSING_MERCHANT`, `MISSING_PURCHASE_DATE`, `MISSING_CURRENCY`, `MISSING_TOTAL` |
| The purchase date is not after today (server date) | `PURCHASE_DATE_IN_FUTURE` |
| A line item has a printed line total | `LINE_TOTAL_MISSING` |
| A line with quantity, unit price and line total satisfies `quantity × unit price = line total`, less the line discount when line totals are net of discounts | `LINE_TOTAL_MISMATCH` |
| The line totals plus the adjustments (signs as printed), plus the taxes when they are added on top, equal the total | `TOTAL_MISMATCH` |

Negative amounts are never a finding on their own, so discounts, returns and refunds validate. A line discount reduces the amount by its magnitude, whichever sign is printed. A line without quantity or unit price can't be checked and is not a finding. The receipt check runs only when the total and every line total are printed and there is at least one line item.

The model does not say whether a line total is net of the line discount or printed before it, nor whether the taxes are included in the prices or added on top, so each has two readings. A receipt is `VALID` only if one reading holds throughout: the same discount reading for every line and the receipt check, and either all taxes included or all taxes on top. Findings are reported under the discount reading that explains the most lines (net before gross on a tie).

All amounts are compared with an absolute rounding tolerance, `RECEIPT_VALIDATION_ROUNDING_TOLERANCE` (default `0.01`, not negative, inclusive). It is in units of the receipt's currency and is the same number for every currency, whatever its decimal places. Check the outcome with read-only SQL:

```sql
SELECT r.MERCHANT_NAME, r.TOTAL_AMOUNT, r.VALIDATION_STATUS,
       f.FINDING_NUMBER, f.CODE, f.LINE_NUMBER, f.MESSAGE
FROM HEX_RECEIPTS r LEFT JOIN HEX_RECEIPT_VALIDATION_FINDINGS f ON f.RECEIPT_ID = r.RECEIPT_ID
ORDER BY r.CREATED_AT DESC, f.FINDING_NUMBER;
```

Settings: [Configuration](CONFIGURATION.md#receipt-extraction).

## Receipt duplicate detection

Every new receipt is compared with the receipts stored earlier in the same knowledge base, with deterministic rules and no model call (domain class `ReceiptDuplicateDetector`). Receipts of other knowledge bases are never compared.

- The receipt stage reads the stored file before the model call and records its SHA-256 as `HEX_RECEIPTS.CONTENT_FINGERPRINT`. A missing file fails the job with `Stored file not found for documentId: <id>`.
- The comparison runs in the receipt's result transaction, after the job row and then the knowledge base row (`HEX_KNOWLEDGE_BASES`) are locked. The candidates are the earlier receipts with the same fingerprint or the same purchase date. The outcome is written with the receipt rows, the job's progress and `ReceiptExtracted`.
- The knowledge base lock makes receipts of the same knowledge base take turns for this short transaction, so each one is compared with every receipt stored before it, also when several message consumers run. Of two identical files uploaded at the same moment, one is `UNIQUE` and the other `CONFIRMED`. Receipts of different knowledge bases don't wait for each other, and the model call runs before the lock.

The first rule that matches decides. The original is the earliest stored receipt that matches.

| `DUPLICATE_STATUS` | Rule |
|---|---|
| `CONFIRMED` | The file content is identical (same fingerprint) to an earlier receipt's, whatever data was extracted from it |
| `SUSPECTED` | A different file whose receipt data matches an earlier receipt that is not itself `CONFIRMED` (see below) |
| `UNIQUE` | Nothing matched |
| `PENDING` | Never checked: a new receipt has it only in memory, before duplicate detection runs |

Receipt data matches when:

- both receipts have a merchant, purchase date, currency and total;
- the merchant names are equal after normalization: Unicode NFKC, lower case, letters and digits only, so `LIDL Kft.` matches `Lidl Kft`, but accents still count;
- the purchase date, currency and total are equal (amounts by value, so `2.5` equals `2.50`);
- if both print a purchase time, the times are equal to the minute;
- if both list line items and every line of both has a printed line total, both have the same number of lines and the same line totals in any order. Otherwise the line items neither confirm nor rule out a match.

So two purchases at the same merchant on the same day with different totals are not flagged.

A duplicate keeps its document and its data. `DUPLICATE_OF_RECEIPT_ID` refers to the original. Duplicates never fail the ingestion job. `CONFIRMED` marks a receipt that spending figures must not count, and `SUSPECTED` flags a receipt for review because it may be a genuine second purchase.

Chat retrieval:

- A `CONFIRMED` duplicate is not indexed for chat. Its job completes right after the receipt is stored, so the knowledge base has the file's chunks only once (the original's), and vector, BM25 and document-wide retrieval see the purchase once. The upload progress shows the document as ready like any other; the log line `Confirmed duplicate receipt, completing without vector indexing` names it.
- `UNIQUE`, `SUSPECTED` and `PENDING` receipts are indexed like any other receipt (unless `RECEIPT_INDEXING_ENABLED=false`). A `SUSPECTED` receipt is never excluded automatically.
- `ReceiptExtracted` carries the stored duplicate status, also when the receipt stage re-runs for an already stored receipt, so a redelivery or stall recovery makes the same decision.

Check the outcome with read-only SQL:

```sql
SELECT r.MERCHANT_NAME, r.PURCHASE_DATE, r.TOTAL_AMOUNT, r.DUPLICATE_STATUS,
       o.MERCHANT_NAME AS ORIGINAL_MERCHANT, o.CREATED_AT AS ORIGINAL_STORED_AT
FROM HEX_RECEIPTS r LEFT JOIN HEX_RECEIPTS o ON o.RECEIPT_ID = r.DUPLICATE_OF_RECEIPT_ID
ORDER BY r.CREATED_AT DESC;
```

A person decides `SUSPECTED` receipts in the [review view](#receipt-review-and-correction).

> **Planned:** spending analytics that leave out `CONFIRMED` duplicates are on the [roadmap](ROADMAP.md) and not implemented.

## Product normalization and categorization

Every line item of a new receipt gets a normalized product name and a category. The printed values (description, quantity, prices, totals) and the validation outcome stay as extracted. Each item is stored with one complete product (`HEX_RECEIPT_LINE_ITEMS.PRODUCT_NAME` and `CATEGORY_CODE`). A receipt's items are either all normalized or, for line items stored before this existed, none.

**Categories** are reference data in `HEX_PRODUCT_CATEGORIES` (Liquibase `013-create-product-categories.xml`): `FOOD`, `BEVERAGES`, `ALCOHOL`, `TOBACCO`, `HOUSEHOLD`, `PERSONAL_CARE`, `HEALTH`, `BABY`, `PET`, `CLOTHING`, `ELECTRONICS`, `LEISURE`, `TRANSPORT`, `SERVICES`, `DEPOSIT` (bottle and packaging deposit) and `OTHER`. The set is flat; changing it is a Liquibase change.

**Mappings** in `HEX_PRODUCT_MAPPINGS` (`014-create-product-mappings.xml`) map a printed name to a product and category, and are reused for later receipts:

- They are global: a mapping learned from one knowledge base is used in every other.
- The key is the printed name and, optionally, the merchant, both compared after normalization: whitespace runs (also non-breaking spaces) become one space, the ends are trimmed, and the text is lower-cased with `Locale.ROOT`. Punctuation, digits and accents count, and there is no fuzzy matching, so `TEJ 2,8%  1L` matches `tej 2,8% 1l`, but `TEJ 2.8% 1L` does not. A blank merchant counts as none.
- Lookup uses the receipt's merchant's mapping first, then the mapping for any merchant (`MERCHANT_KEY` empty).

**Resolution** runs in the receipt stage after validation, before the result transaction:

1. Every distinct printed name (by key) is looked up. A known name needs no model call.
2. The unknown names of the receipt go to the chat provider in one call (`SpringAiProductNormalizer`, port `ProductNormalizer`, Spring AI structured output). The model gets the merchant, the category codes and names and the numbered printed names, and must return exactly one entry per number: the printed name copied, a short generic English product name without brand, size or price, and one category code. A missing, repeated or unexpected number, a different echoed name or a blank product name fails the stage.
3. A returned category from the set, `OTHER` included, becomes a new mapping. It is stored under the receipt's merchant when one is printed, otherwise for any merchant. A category outside the set (or none) files the item under `OTHER` without a mapping, with a warning in the log, so that name goes to the model again on the next receipt.

A receipt without line items makes no lookup and no model call.

**Storing.** The new mappings are inserted in the receipt's result transaction, after the job and knowledge base locks and the duplicate check, and before the receipt rows. They are inserted in key order with `INSERT … ON CONFLICT DO NOTHING` on the unique key (`UNIQUE NULLS NOT DISTINCT (PRINTED_NAME_KEY, MERCHANT_KEY)`). When two receipts learn the same key at the same time, the first committed mapping wins: the other insert waits for it, inserts nothing, re-reads the stored mapping in the same transaction and uses its product for the receipt, so receipt rows always agree with the mapping. Key order makes a deadlock between two such receipts unlikely but not impossible; a deadlock fails the stage like any other database error. A late or duplicate result stores no mapping. A `CONFIRMED` duplicate is normalized like any other receipt.

Check the outcome with read-only SQL:

```sql
-- Line items with their product and category
SELECT r.MERCHANT_NAME, r.PURCHASE_DATE, i.DESCRIPTION, i.PRODUCT_NAME, c.CODE, c.NAME, i.LINE_TOTAL
FROM HEX_RECEIPTS r
JOIN HEX_RECEIPT_LINE_ITEMS i ON i.RECEIPT_ID = r.RECEIPT_ID
LEFT JOIN HEX_PRODUCT_CATEGORIES c ON c.CODE = i.CATEGORY_CODE
ORDER BY r.CREATED_AT DESC, i.LINE_NUMBER;

-- Stored mappings (an empty MERCHANT_KEY applies to every merchant)
SELECT m.PRINTED_NAME_KEY, m.MERCHANT_KEY, m.PRODUCT_NAME, m.CATEGORY_CODE, m.CREATED_AT
FROM HEX_PRODUCT_MAPPINGS m
ORDER BY m.PRINTED_NAME_KEY, m.MERCHANT_KEY NULLS FIRST;
```

Settings: [Configuration](CONFIGURATION.md#product-normalization).

A wrong category is corrected per line item in the [review view](#receipt-review-and-correction), which also replaces the mapping for that printed name.

## Receipt review and correction

A person can review stored receipts, correct their data, change the category of a line item and decide suspected duplicates. It works on the stored `Receipt` only: no ingestion stage runs, no event is published, and the document, the ingestion job and the chat index are not touched. Every action runs in one short transaction that first locks the receipt row, and records `HEX_RECEIPTS.REVIEWED_AT` (empty until a person has reviewed the receipt; Liquibase `011-create-receipts.xml`).

| Endpoint | Action |
|---|---|
| `GET /api/receipts?knowledgeBaseId=&validationStatus=&duplicateStatus=` | Lists receipts, latest stored first. Every parameter is optional; an unknown status is a `400` |
| `GET /api/receipts/{receiptId}` | Shows one receipt with numbered line items (and their products and categories), adjustments, taxes, validation findings, duplicate status and `reviewed` |
| `GET /api/receipts/categories` | Lists the product categories a line item can be filed under |
| `PUT /api/receipts/{receiptId}` | Corrects the receipt |
| `PUT /api/receipts/{receiptId}/line-items/{lineNumber}/category` | Changes the category of a line item |
| `POST /api/receipts/{receiptId}/duplicate/confirm` and `/duplicate/dismiss` | Decides a suspected duplicate |

Errors are `ProblemDetail` responses: `404` for an unknown receipt, `400` for invalid input (a malformed id, an unknown category, a currency that is not an ISO 4217 code, a line number the receipt does not have), `409` when the action does not fit the receipt's state.

**Correction.** The request carries all header values (merchant, purchase date and time, currency, total) and all line items (description, quantity, unit price, discount, line total), and replaces what is stored, so a line item can be added or removed. A value left out is not printed. Adjustments and taxes stay as extracted and can't be edited. The receipt is [validated](#receipt-validation) again with the same rules and replaces its earlier status and findings, so a receipt whose findings are resolved becomes `VALID`; one that still doesn't add up stays `NEEDS_REVIEW` with the new findings, and is still recorded as reviewed. The [duplicate check](#receipt-duplicate-detection) is not repeated. A correction needs a description for every line item and at least one line item or a total. A line item keeps the product and category of the earlier line item with the same description; any other line item gets the product of a stored mapping (the merchant's before the one for any merchant) or, without one, its description under category `OTHER`. No model is called.

**Category change.** The line item and every line item of the same receipt with the same printed name (compared like a [mapping key](#product-normalization-and-categorization)) get the category, and the product name when the request gives one. The change is also stored as the mapping for that printed name, replacing an earlier mapping with the same key: at the receipt's merchant when one is printed, otherwise for any merchant. A later receipt's line items with that name therefore resolve to the corrected product without a model call. The receipt and the mapping are written in one transaction. A mapping for any merchant applies in every knowledge base. The category must be one of the reference categories. A receipt stored before product normalization existed has no products to change (`409`).

**Duplicate decision.** Only a `SUSPECTED` receipt can be decided, otherwise the answer is `409`. Confirming sets `CONFIRMED` and keeps `DUPLICATE_OF_RECEIPT_ID`; spending figures must not count it. Dismissing sets `UNIQUE` and clears `DUPLICATE_OF_RECEIPT_ID`, so the receipt is no longer flagged. Nothing is deleted.

**Review view.** The **Receipts** button in the workspace page's top bar opens a dialog. Its list can be filtered by validation status (default: needs review), duplicate status and the active knowledge base. Selecting a receipt shows its findings and an editable form with the header values and line items, an *Add line* button and a category selector per line item. Category selectors and the duplicate buttons are disabled while there are unsaved edits, because they reload the receipt. Amounts are sent as typed numbers, with a comma or a point as the decimal separator.

Check the outcome with read-only SQL:

```sql
SELECT r.RECEIPT_ID, r.MERCHANT_NAME, r.VALIDATION_STATUS, r.DUPLICATE_STATUS, r.REVIEWED_AT
FROM HEX_RECEIPTS r
ORDER BY r.REVIEWED_AT DESC NULLS LAST;
```

## Chunking and indexing

- **Chunking** (`adapter.chunking: nlp`): the page texts are split into paragraphs and sentences with ICU4J, using the document's language, and packed into chunks of at most 250 tokens with 40 tokens of overlap (token counts from JTokkit).
- **Embedding:** every chunk is embedded with the configured embedding provider and model, prefixed with `EMBEDDING_DOCUMENT_PREFIX`. Chunks are embedded and stored in batches of 20.
- **Vector index:** chunks are stored in `vector_store` (pgvector, HNSW index, cosine distance) with metadata such as `documentId`, `knowledgeBaseId`, `pageNumber` and `chunkOrder`, so every search is scoped to one knowledge base.
- **Lexical index:** with the `hybrid` Liquibase context, a ParadeDB BM25 index over `lexical_content` is maintained on the same table ([hybrid retrieval](RETRIEVAL-AND-CHAT.md#hybrid-retrieval-prerequisites)).
- **Idempotency:** vector ids are deterministic, so re-indexing replaces a document's vectors and removes obsolete chunks.

The indexing result is recorded with `DocumentVectorIndexed`, and the job completes.

## Failure behaviour

- A failing stage never throws past its boundary. It commits a `…Failed` event, and the job ends `FAILED` with a meaningful error, including document classification, receipt extraction and product normalization when the chat model cannot be reached. A failed product normalization stores neither the receipt nor any mapping.
- A job that stops making progress, for example because its next event was dead-lettered, is re-driven by stall recovery and fails with `Ingestion stalled at stage <stage> after <n> recovery attempts` if it still makes no progress ([stalled job recovery](EVENT-DELIVERY.md#stalled-job-recovery)).
- Redelivered events never create a second job per document, re-run a finished job or change its final status.

## Limitations

- Supported uploads are PDF, JPEG and PNG. Images are OCR-ed as one page after preprocessing. Blurred photos, skew beyond the deskew limit, perspective distortion, light text on a dark background and complex layouts (for example right-aligned price columns that Tesseract reads as a separate block) are still recognized poorly. An image with no recognizable text fails with `No text could be recognized in the image`. Images larger than 50 million pixels, CMYK JPEGs and other files the Java image decoder cannot read fail with `Image could not be read`. Multi-image documents and other image formats (TIFF, HEIC, WebP) are not supported.
- OCR accuracy depends on document quality and the installed language data. Complex tables, mathematical expressions and document layouts may not be extracted perfectly. On the receipt samples, digits and separators are misread (`2:34:17` as `2:30:17`, `$29.00` as `$2900`, `0` as `@`), and such errors reach chat answers and stored receipt values (measured in the [receipt suite](RAG-EVALUATION.md#baseline-results)). No generic OCR setting removed them; the causes and the decision to keep the configuration are in the [numeric field investigation](OCR-PREPROCESSING.md#numeric-field-investigation) ([#70](https://github.com/hirannor/HexaDocs/issues/70)).
- Document classification knows only `GENERAL` and `RECEIPT`, sees only the leading `DOCUMENT_CLASSIFIER_MAX_INPUT_CHARACTERS` of the text, and can misclassify. The type is not shown in the UI or editable. Every ingestion needs the chat model: when it is unreachable, the job fails.
- Receipt extraction copies what the OCR text and the model give; OCR errors and model mistakes end up in the stored values. The stored values can be corrected in the [review view](#receipt-review-and-correction). An ambiguous numeric date is stored without a date and is not told apart from a missing one: both get the `MISSING_PURCHASE_DATE` finding. The order check only sees the OCR text, so a misread date can be kept as the model read it. Whether a title is a merchant is the model's decision, without a deterministic check. Extraction counts towards the stall threshold, and the upload progress shows `Indexing…` while it runs. With `RECEIPT_INDEXING_ENABLED=false` a receipt is not searchable in chat.
- [Receipt validation](#receipt-validation) checks that the extracted figures agree with each other, not that they are right. A mistake that happens to reconcile passes: in a test, the model added a tax line that was not printed, and a receipt whose total was 0.50 above its line total became `VALID`. The model also decides which values are line items and adjustments, so a wrong split is flagged only if it breaks the arithmetic.
- Validation cannot tell a receipt that is genuinely not itemized from one whose items were not extracted: with no line items the total is not reconciled and the receipt can be `VALID`. The receipt model has no subtotal, so subtotals are not checked. Validation runs at extraction and again after each correction in the [review view](#receipt-review-and-correction), and a purchase date in a time zone ahead of the server can be reported as in the future.
- [Receipt duplicate detection](#receipt-duplicate-detection) finds a re-photographed or re-scanned receipt only if OCR and the model extract the same merchant, date, currency and total both times; a misread value means `UNIQUE`. A `CONFIRMED` duplicate that was indexed before confirmed duplicates were kept out of indexing keeps its chunks, and there is no entry point to remove them. A `CONFIRMED` receipt never becomes searchable later, and a `SUSPECTED` receipt is indexed before anyone decides it, so a duplicate confirmed in the review view keeps its chunks and stays retrievable in chat. Receipts are compared in the order the receipt stage stores them, so which of two duplicates is the original depends on which finishes extraction first, not on the upload order.
- [Product normalization](#product-normalization-and-categorization) trusts the model: a wrong product name or category becomes a mapping and is reused for every later receipt with that printed name, in every knowledge base. A wrong category is corrected per line item in the [review view](#receipt-review-and-correction), which replaces the mapping for that printed name (at the receipt's merchant, or for any merchant when none is printed, and then in every knowledge base); there is no view that lists, edits or deletes mappings as such, and the line items of other receipts keep their product. Names match exactly after whitespace and case normalization, so OCR variants of one product (`TEJ 2,8%` and `TEJ 2.8%`) are separate mappings and each costs a model call. A receipt with unknown names needs one more model call. Line items stored before normalization existed have no product, and nothing normalizes them afterwards.
- [Receipt review](#receipt-review-and-correction) corrects printed values, not the document: adjustments and taxes can't be edited, a correction does not repeat the duplicate check or change what chat retrieves. There is no bulk editing and no history of who changed what.
- Changing the embedding model requires re-indexing, and changing its dimensions also a `vector_store` schema change ([Configuration](CONFIGURATION.md#openai-chat-and-embeddings)).
