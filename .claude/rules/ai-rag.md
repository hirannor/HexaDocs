---
paths:
  - "src/main/java/**/adapter/ai/**"
  - "src/main/java/**/adapter/classification/**"
  - "src/main/java/**/adapter/chunking/**"
  - "src/main/java/**/adapter/extraction/**"
  - "src/main/resources/prompts/**"
---

# AI, retrieval, chunking and extraction adapters

- Spring AI types stay in `adapter/ai`. The application only sees `LlmClient`, `KnowledgeStore`, `DocumentContentReader`, `ConversationMemory`, `QueryRewriter`, `ChatPromptFactory` and `PromptProvider`.
- Adding a prompt:
  1. Add a `.txt` file under `prompts/chat/`.
  2. Add a `PromptType` constant with Javadoc.
  3. Register its path in `ClasspathPromptProvider.createPromptPaths()`.
  4. Add a `ChatPromptFactory` method implemented in `DefaultChatPromptFactory`.
  - Placeholders are positional `%s`, filled with context first and question second.
  - Keep the `<task>/<context>/<question>` layout and the exact fallback sentence `I don't know based on the provided documents.`
- Retrieval settings live in `SpringAiConfigurationProperties`, a record validated in its compact constructors. Back each new setting with an env var in `application.yaml`, `.env.example` and the README. Don't hard-code tuning values.
- Scope every search path to the knowledge base: the vector filter expression, the `Bm25Search` `WHERE` clause and `SpringAiPgVectorDocumentContentReader`.
- Hybrid search = `vectorSearch(candidateTopK)` + `Bm25Search` + `ReciprocalRankFusion` (`1/(k+rank)`, ties broken by id). Keep fusion deterministic. Fused results add the metadata keys `retrievalStrategy`, `fusionScore`, `vectorScore` and `bm25Score`.
- `SpringAiQueryRewriter` must fall back to the original question on any suspicious output. Extend `sanitize` rather than trusting raw LLM text.
- Some constants define behaviour: `NlpTextChunker` (250/40 tokens), `HybridPdfTextExtractor` (50 alphanumeric characters, 2% replacement ratio, 300 DPI), `DefaultContextBuilder` (8,000 characters) and `DocumentVectorIndexingService` (batch size 20). Changing them affects retrieval quality. Re-index and run the full R01–R07 regression in `docs/RAG-EVALUATION.md` afterwards. Changes in these adapters and prompts are on the ingestion, retrieval or answer path, so they meet the full-regression criterion in `CLAUDE.md` → Verification.
- Text extraction by media type:
  - Each `TextExtractor` declares its media types (`mediaTypes()`), and `TextExtractorSelection` picks the extractor from the document's recorded media type. `HybridPdfTextExtractor` (`application/pdf`) and `OcrImageTextExtractor` (`image/jpeg`, `image/png`) exist today.
  - OCR goes through `infrastructure/ocr/OcrEngine`, implemented once in `adapter/ocr/tesseract/` (Tesseract setup, thread-safe calls). Extractors never configure Tesseract themselves.
  - Image preprocessing (`ImagePreprocessor` in `adapter/extraction/image/`, `IMAGE_PREPROCESSING_*`) runs on the image path only. Its steps and defaults were chosen by measurement (`docs/OCR-PREPROCESSING.md`). Rerun `OcrPreprocessingEvaluationTest` (opt-in) when changing them, and keep it off the PDF path.
- Planned (ROADMAP Phase 1–2):
  - Other media types get new `TextExtractor` implementations that declare their media types and use `OcrEngine`.
  - `HybridPdfTextExtractor` behaviour must not change.
  - An AI document classifier is a new port and adapter. `QueryClassifier` and `RuleBasedQueryClassifier` are the precedent for the shape.
