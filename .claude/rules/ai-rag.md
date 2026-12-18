---
paths:
  - "src/main/java/**/adapter/ai/**"
  - "src/main/java/**/adapter/classification/**"
  - "src/main/java/**/adapter/chunking/**"
  - "src/main/java/**/adapter/extraction/**"
  - "src/main/resources/prompts/**"
---

# AI, retrieval, chunking and extraction adapters

- Spring AI types stay in `adapter/ai`. The application only sees `LlmClient`, `KnowledgeStore`, `DocumentContentReader`, `ConversationMemory`, `QueryRewriter`, `DocumentClassifier`, `ReceiptExtractor`, `ProductNormalizer`, `ChatPromptFactory` and `PromptProvider`.
- `adapter/ai` is split by the application context a class serves: `chat`, `prompt`, `retrieval`, `document`, `receipt` and `vectorstore` (table in `docs/ARCHITECTURE.md`). `SpringAiConfiguration` and `SpringAiConfigurationProperties` stay in the root, and the configuration's scan covers the subpackages. Put a new class in the package of the context it serves. Classes stay package-private, except where another package (or a test) must construct them (`ClasspathPromptProvider`).
- Adding a prompt:
  1. Add a `.txt` file under `prompts/chat/`.
  2. Add a `PromptType` constant with Javadoc.
  3. Register its path in `ClasspathPromptProvider.createPromptPaths()`.
  4. Add a `ChatPromptFactory` method implemented in `DefaultChatPromptFactory`.
  - Placeholders are positional `%s`, filled with context first and question second.
  - Keep the `<task>/<context>/<question>` layout and the exact fallback sentence `I don't know based on the provided documents.`
- Retrieval settings live in `SpringAiConfigurationProperties`, a record validated in its compact constructors. Back each new setting with an env var in `application.yaml`, `.env.example` and `docs/CONFIGURATION.md` (with the source of its default and any difference between the sources). Don't hard-code tuning values.
- Scope every search path to the knowledge base: the vector filter expression, the `Bm25Search` `WHERE` clause and `SpringAiPgVectorDocumentContentReader`.
- Hybrid search = `vectorSearch(candidateTopK)` + `Bm25Search` + `ReciprocalRankFusion` (`1/(k+rank)`, ties broken by id). Keep fusion deterministic. Fused results add the metadata keys `retrievalStrategy`, `fusionScore`, `vectorScore` and `bm25Score`.
- `SpringAiQueryRewriter` must fall back to the original question on any suspicious output. Extend `sanitize` rather than trusting raw LLM text.
- Document classification (`SpringAiDocumentClassifier`, port `application/document/port/classification/DocumentClassifier`):
  - It is picked up by `SpringAiConfiguration`'s scan, like the query rewriter, and has no selector of its own. Settings are `adapter.ai.document-classifier.*` (`DOCUMENT_CLASSIFIER_*`, model defaults to `CHAT_MODEL`), validated in `DocumentClassifierProperties`.
  - Its prompts live in `prompts/document-classifier/` (they are not chat prompts) and are registered as `PromptType.DOCUMENT_CLASSIFIER_*` in `ClasspathPromptProvider`. The user prompt has one `%s`: the leading `max-input-characters` of the text.
  - Parse strictly: only an exact `DocumentType` name (after stripping quotes, markdown, punctuation and `<think>` blocks) is accepted. Anything else is uncertain and returns `GENERAL`. Never catch model-call failures in the adapter: they must fail the stage.
  - A new `DocumentType` needs the enum constant, `DocumentTypeEntity` and both mappers, and a prompt update. The parser picks up new names automatically.
- Receipt extraction (`SpringAiReceiptExtractor`, port `application/receipt/port/extraction/ReceiptExtractor`):
  - Same wiring as the classifier: picked up by `SpringAiConfiguration`, settings `adapter.ai.receipt-extractor.*` (`RECEIPT_EXTRACTOR_*`), prompts in `prompts/receipt-extractor/` (`PromptType.RECEIPT_EXTRACTOR_*`). The user prompt has two `%s`: the receipt text, then the JSON format from `BeanOutputConverter`.
  - The model only copies printed values and never calculates (financial calculations belong in SQL). Parse strictly into `ExtractedReceipt`: invalid JSON, dates, times, currency codes or incomplete entries throw, and a text over `max-input-characters` fails instead of being cut. Never catch model-call failures in the adapter.
  - Verify prompt changes with the receipt samples (`samples/receipt_*.png`, plus a synthetic receipt with items, an item discount, a receipt discount and VAT) and read-only SQL against the receipt tables.
- Product normalization (`SpringAiProductNormalizer`, port `application/receipt/port/normalization/ProductNormalizer`):
  - Same wiring: settings `adapter.ai.product-normalizer.*` (`PRODUCT_NORMALIZER_*`), prompts in `prompts/product-normalizer/` (`PromptType.PRODUCT_NORMALIZER_*`). The user prompt has four `%s`: merchant, categories, numbered printed names, JSON format.
  - Called only for printed names without a stored mapping (`ReceiptProductResolver`). Parse strictly: a missing, repeated or unexpected entry number, a different echoed name or a blank product name throws. A category outside the given set is returned as `null`, never guessed; the application files it under `OTHER` without a mapping. Never catch model-call failures in the adapter.
- Some constants define behaviour: `NlpTextChunker` (250/40 tokens), `HybridPdfTextExtractor` (50 alphanumeric characters, 2% replacement ratio, 300 DPI), `DefaultContextBuilder` (8,000 characters) and `DocumentVectorIndexer` (batch size 20). Changing them affects retrieval quality. Re-index and run the full R01–R07 regression in `docs/RAG-EVALUATION.md` afterwards. Changes in these adapters and prompts are on the ingestion, retrieval or answer path, so they meet the full-regression criterion in `CLAUDE.md` → Verification.
- Text extraction by media type:
  - Each `TextExtractor` declares its media types (`mediaTypes()`), and `TextExtractorSelection` picks the extractor from the document's recorded media type. `HybridPdfTextExtractor` (`application/pdf`) and `OcrImageTextExtractor` (`image/jpeg`, `image/png`) exist today.
  - OCR goes through `infrastructure/ocr/OcrEngine`, implemented once in `adapter/ocr/tesseract/` (Tesseract setup, thread-safe calls). Extractors never configure Tesseract themselves.
  - Image preprocessing (`ImagePreprocessor` in `adapter/extraction/image/`, `IMAGE_PREPROCESSING_*`) runs on the image path only. Its steps and defaults were chosen by measurement (`docs/OCR-PREPROCESSING.md`). Rerun `OcrPreprocessingEvaluationTest` (opt-in) when changing them, and keep it off the PDF path.
- Extending:
  - A new media type gets its own `TextExtractor` that declares it and uses `OcrEngine` (see `CLAUDE.md` → Implemented vs planned for the other places that list media types).
  - `HybridPdfTextExtractor` behaviour must not change.
  - A new document type gets its own `DocumentProcessingStrategy`; processing branches on `Document.documentType()` after `DocumentClassified`.
- Documentation (see `CLAUDE.md` → Documentation):
  - Extraction, OCR, preprocessing, classification, receipt extraction and chunking behaviour lives in `docs/INGESTION.md`.
  - Query classification, rewriting, retrieval, context building and answer behaviour lives in `docs/RETRIEVAL-AND-CHAT.md`.
  - The behaviour-defining constants above are listed under "Fixed settings" in `docs/CONFIGURATION.md`. Changing one updates that row.
