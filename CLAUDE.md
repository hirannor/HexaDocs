# HexaDocs

Event-driven RAG / document-intelligence service built with Hexagonal Architecture and DDD.
Single Maven module, base package `io.github.hirannor.hexadocs`.

## Technology stack (from `pom.xml`, `docker-compose.yaml`)
- Java 25, Spring Boot 4.2 (webmvc, websocket/STOMP, Thymeleaf, Data JPA, Liquibase, AMQP, actuator), Jackson 3 (`tools.jackson.*`)
- Spring AI 2.1: Ollama + OpenAI chat/embedding starters, pgvector vector store, JDBC session memory
- PostgreSQL via ParadeDB image: pgvector (HNSW, cosine) + `pg_search` BM25
- RabbitMQ, Apache PDFBox 3, Tess4J/Tesseract OCR, ICU4J, JTokkit
- Frontend: one Thymeleaf page + vanilla ES modules, STOMP.js from CDN, no bundler

## Commands
- Build + tests: `./mvnw verify` (Windows: `mvnw.cmd verify`). CI runs the same on JDK 25.
- Full stack: `docker compose up -d`. For a GPU, add `-f docker-compose.yaml -f docker-compose.{nvidia|amd|amd-wsl}.yaml`.
- Infra only, app from the IDE: `docker compose up -d postgres rabbitmq ollama ollama-init`, then run `HexaDocsApplication` with the `.env` values as run-configuration env vars (Postgres host port is 5342). The host needs Tesseract and `TESSDATA_PREFIX`.
- Tests are plain unit tests (no Spring context, no database), for example `HybridPdfTextExtractorTest` (PDF extraction characterization, OCR engine mocked), `IngestionJobTest` and `ApplicationLayerArchitectureTest`. See `.claude/rules/testing.md`.
- Build, CI, IDE setup, host Tesseract and the pre-release schema policy for humans: `docs/DEVELOPMENT.md`.
- Backlog issue: `/implement-github-issue <number>` (manual only) runs analysis → branch → approved plan → implementation → verification → commit and push → pull request. It never merges the PR or closes the issue; the user reviews and merges manually. The `gh` CLI may be missing from PATH in the tool shells (`C:\Program Files\GitHub CLI\gh.exe`).
- Hard bugs and performance regressions: the `diagnosing-bugs` skill (feedback loop → reproduce → hypotheses → fix with regression test). `implement-github-issue` runs it for defect issues before the plan, without repository changes until the plan is approved. Adapted from [mattpocock/skills](https://github.com/mattpocock/skills) (MIT, license in the skill folder).

## How to use these instructions
- The patterns below describe how the code is written **today**. Follow them by default so new code matches.
- They are not immutable. If a pattern doesn't fit a new requirement, deviate deliberately and say why. Keep the dependency direction and the port/adapter boundaries intact.
- Known inconsistencies exist (noted in the rules). Don't copy outliers, and don't refactor them unless asked.
- The same applies to the path rules in `.claude/rules/` and the skills in `.claude/skills/`. Their steps are the default way, not fixed constraints. The hard constraints are the dependency direction, the port/adapter boundaries, and the roadmap constraints below (data placement, unchanged PDF behaviour).

## Architecture
Dependency direction: `adapter → application → domain`. All layers may use `infrastructure`. `application` never imports `adapter`. `domain` has no Spring or framework imports. Spring AI, JPA, AMQP, PDFBox and Tesseract types live only in adapters.

- `domain/<aggregate>/`: aggregate (`extends AggregateRoot`), `XId`, builder, commands, domain events, repository interface, `XNotFound`
- `application/<ctx>/usecase/`: inbound ports (use-case interfaces and their commands/results)
- `application/<ctx>/port/<concern>/`: outbound ports and DTO records
- `application/<ctx>/service/`: package-private `@Service` implementations and application events
- `application/ingestionpipeline/`, `application/chat/event/`, `application/receipt/event/`: `@EventListener` orchestration
- **Use cases are entry points.** Only inbound adapters, `@EventListener` handlers and the recovery scheduler call them. An application service (including processing strategies) never depends on a use case or another application service. It uses domain repositories, aggregate behaviour, outbound ports, `infrastructure` abstractions and focused internal components (`DocumentVectorIndexer`). Don't wrap a use case in a port to get around this. `ApplicationLayerArchitectureTest` enforces it (details in `.claude/rules/application.md`).
- `adapter/<kind>/<impl>/`: inbound adapters (REST, WebSocket, GUI, Rabbit listener) and outbound adapters (ai, persistence, messaging, extraction, chunking, classification, file)
- `infrastructure/`: `AggregateRoot`, `Command`, `DomainEvent`, `ApplicationEvent`, `Message`, `MessagePublisher`, `messaging/outbox/` (`OutboxRepository`, `OutboxMessage`) and `ocr/OcrEngine`
- Repository interfaces for **shared technical concerns** (such as the outbox) belong in `infrastructure`, not in `domain` (business aggregates) or `application` (use-case ports). They have no aggregate, events or use case.
- Adapters depend on interfaces, never on another adapter's classes. The RabbitMQ adapter uses `OutboxRepository`, and the JPA adapter implements it in `adapter/persistence/jpa/outbox/`. Likewise, text extractors use `OcrEngine`, which the Tesseract adapter (`adapter/ocr/tesseract/`) implements.

## Wiring (non-obvious)
- The root component scan **excludes `adapter..*`**. A new adapter needs three things: an `XConfiguration` (`@Configuration @ComponentScan @ConditionalOnProperty("adapter.<kind>" = "<impl>")`), an entry in `@Import` on `HexaDocsApplication`, and a selector under `adapter:` in `application.yaml`.
- DataSource, JPA and Liquibase autoconfiguration are excluded. `JpaPersistenceConfiguration` builds them.
- The RabbitMQ messaging adapter needs an `OutboxRepository` bean, which the JPA persistence adapter (`adapter.persistence=spring-data-jpa`) provides.
- The PDF extraction adapter needs an `OcrEngine` bean, which the Tesseract OCR adapter (`adapter.ocr=tesseract`) provides.
- Every `TextExtractor` bean declares its media types. `TextExtractorSelection` (application) picks one by the document's recorded media type. Startup fails if there is none or two claim the same type. An unregistered type fails the extraction stage.

## Event flow
Services publish through `MessagePublisher`. Messages go to RabbitMQ (one exchange and queue, routing key `messages`), then `RabbitMqMessageListener` hands them to Spring's `ApplicationEventPublisher`, which calls the `@EventListener`s.
- Ingestion events go through a transactional outbox (`HEX_OUTBOX_MESSAGES`):
  - `publish` appends through `OutboxRepository` in the caller's transaction, or in its own short transaction if there is none.
  - `OutboxRelay` claims rows (`SKIP LOCKED`), sends them with publisher confirms and retries with backoff. `OutboxCleanup` deletes published rows after the retention.
  - Delivery is at-least-once, so consumers must stay idempotent.
- A new ingestion event type **must** be added to `RabbitMqMessagePublisher.OUTBOX_ROUTED`. Unlisted types (`KnowledgeBaseCreated`, `AnswerGenerated`) are sent directly.
- Respect the outbox transaction boundaries. Keep OCR, parsing and embedding calls outside database transactions. Write a stage's result and its success event in one short transaction (see `DocumentTextExtractionService`). Publish a `*Failed` event only after that transaction has rolled back.
Ingestion chain: `DocumentRegistered → IngestionJobStarted → DocumentTextExtracted | …Failed → DocumentClassified | …Failed → processing by document type (DocumentProcessingFailed) → [RECEIPT: ReceiptProcessingRequested → ReceiptExtracted | ReceiptExtractionFailed] → DocumentVectorIndexed | …Failed → job COMPLETED/FAILED`.
- Processing by document type (`DocumentProcessingService`, use case `DocumentProcessing`) reads the type from the `Document` and runs its `DocumentProcessingStrategy` (package-private, `application/document/service/processing/`). Startup fails unless every `DocumentType` has exactly one strategy. A new document type needs a new strategy, not a handler change.
  - `GENERAL` runs the indexing stage directly (`DocumentVectorIndexer`).
  - `RECEIPT` publishes `ReceiptProcessingRequested`. `ReceiptIngestionEventHandler` then runs receipt extraction (`ReceiptExtracting`) and, after `ReceiptExtracted`, indexes the receipt (`DocumentVectorIndexing`) or, for a `CONFIRMED` duplicate (status carried by `ReceiptExtracted`) and with `RECEIPT_INDEXING_ENABLED=false`, completes the job without indexing.
- Document classification (`DocumentClassificationService`) calls the LLM outside any transaction. In its result transaction it first locks the job (`findByIdForUpdate`; `IngestionJob.markDocumentClassified()` returns `false` when the job is finished or already classified) and only then writes the document type and publishes `DocumentClassified`, so a late or duplicate result never overwrites a committed one. Invalid or uncertain model output is `GENERAL`. A classifier infrastructure failure fails the job.
- Receipt extraction (`ReceiptExtractionService`) works the same way with `markStructuredDataStored()`. The receipt, the job's progress and `ReceiptExtracted` commit together. A finished job is skipped without a model call or event.
- A new event type's package **must** be added to the trusted packages in `RabbitMqMessagingConfiguration.messageConverter()`.
- Pipeline-stage services catch exceptions and publish a `*Failed` event instead of throwing.
- After saving an aggregate: `agg.events().forEach(messages::publish); agg.clearEvents();`.
- Dead-lettering:
  - `messages.queue` dead-letters to `messages.dlx` → `messages.dlq`.
  - Listener failures are retried (`messaging.rabbit.retry.max-attempts`). Poison messages (unparsable body, untrusted or missing type) are not retried.
  - `DeadLetteringMessageRecoverer` then logs the message and rejects it, and the broker keeps its headers.
  - The listener fails at startup if `messages.queue` exists without the DLX arguments (one-off queue migration in `docs/EVENT-DELIVERY.md`). Replay is manual.
- Stall recovery: `StalledIngestionJobRecoveryService` re-drives the current stage of jobs without activity (`UPDATED_AT`) for longer than `INGESTION_STALL_THRESHOLD`.
  - It publishes the stage's existing input event through the outbox, in the same transaction as the `RECOVERY_ATTEMPTS` increment. Stages: `JOB_START`, `TEXT_EXTRACTION` (re-driven with `IngestionJobStarted`), `DOCUMENT_CLASSIFICATION` (`DocumentTextExtracted`), `VECTOR_INDEXING` (`DocumentClassified`), derived from the job's `textExtracted` and `documentClassified` flags.
  - After `INGESTION_RECOVERY_MAX_ATTEMPTS` it fails the job.
  - Job state changes load with `findByIdForUpdate` (row lock). Recovery claims with `SKIP LOCKED`.
  - Limitation: a healthy stage slower than the threshold is re-driven, which repeats expensive work, and can be failed prematurely.

## Java conventions (current style)
- `final` on parameters, locals and fields. Constructor injection only.
- Assign instance fields in the constructor, not at their declaration (`private final Tika tika;` plus `this.tika = new Tika();`). `static final` constants are the exception.
- Services, adapters, controllers and their constructors are package-private. Port and use-case interfaces are public and have Javadoc.
- Records for IDs, commands, events and port DTOs. IDs follow `record XId(UUID uniqueComponent)` with `from(String)`, `generate()` and `asText()`.
- Factory names: commands `issue(..)`, events `record(..)`, aggregates `create(cmd)` / `register(..)`, builders `empty()`, values `of(..)`.
- Domain accessors have no `get` prefix. JPA entities and web DTOs use getters and setters.
- Use-case interfaces are nominalizations (`DocumentUploading`, `KnowledgeBaseCreation`, `QuestionAsking`). Query methods are named `displayAll…`.
- Mappers are `Function<A,B>` classes (`XToEntityMapper`, `XEntityToDomainMapper`, `XToResponseMapper`) created with `new` in the consumer's constructor. They are not beans.
- Logging: `private static final Logger LOGGER`, messages in the form `"Action | key={} | key={}"`.
- IntelliJ default formatting, preferably at most 120 columns. Commit messages: `feat:` / `fix:` / `docs:` / `refactor:` plus a lowercase summary.

## Implemented vs planned
**Implemented:** PDF, JPEG and PNG upload with content-based media type detection (Tika, `DOCUMENT_SUPPORTED_MEDIA_TYPES`), transactional outbox for ingestion events, dead-letter queue and stalled ingestion job recovery, PDFBox text layer with per-page Tesseract OCR fallback, text extractor selection by media type with a shared OCR component (`OcrEngine`; a PDF and an image extractor are registered), image preprocessing before OCR (EXIF orientation, background normalization, upscaling, deskew; images only, `docs/OCR-PREPROCESSING.md`), AI document classification after text extraction (`DocumentType` GENERAL / RECEIPT on `Document`, `HEX_DOCUMENTS.DOCUMENT_TYPE`; port `DocumentClassifier`, adapter `SpringAiDocumentClassifier` in `adapter/ai`, `DOCUMENT_CLASSIFIER_*` settings; the type selects a processing strategy), structured receipt extraction for `RECEIPT` documents (port `ReceiptExtractor`, adapter `SpringAiReceiptExtractor` with Spring AI structured output, `RECEIPT_EXTRACTOR_*` settings; `Receipt` aggregate in `HEX_RECEIPTS` plus line item, adjustment and tax tables; printed values only, no calculation; then RAG indexing unless `RECEIPT_INDEXING_ENABLED=false`), deterministic receipt validation (domain `ReceiptValidator`, applied by `ReceiptExtractionService` before the receipt is stored; `HEX_RECEIPTS.VALIDATION_STATUS` VALID / NEEDS_REVIEW and `HEX_RECEIPT_VALIDATION_FINDINGS`; findings never fail the job; `RECEIPT_VALIDATION_ROUNDING_TOLERANCE`; re-run by every review correction), deterministic duplicate receipt detection per knowledge base (domain `ReceiptDuplicateDetector`, applied by `ReceiptExtractionService` in the result transaction; SHA-256 `HEX_RECEIPTS.CONTENT_FINGERPRINT`, `DUPLICATE_STATUS` UNIQUE / SUSPECTED / CONFIRMED and `DUPLICATE_OF_RECEIPT_ID`; identical file = CONFIRMED, matching data = SUSPECTED; a CONFIRMED receipt is not indexed for chat, its job completes after extraction; nothing is deleted, no analytics yet), product normalization and categorization of receipt line items (domain `domain/product`: `ProductMapping`, `ProductMappingKey`, `ProductCategory`; `HEX_PRODUCT_CATEGORIES` reference data, global `HEX_PRODUCT_MAPPINGS` keyed by normalized printed name and optional merchant, `HEX_RECEIPT_LINE_ITEMS.PRODUCT_NAME` / `CATEGORY_CODE`; internal component `ReceiptProductResolver` applies mappings first, merchant before any merchant, and calls port `ProductNormalizer` (adapter `SpringAiProductNormalizer`, `PRODUCT_NORMALIZER_*`) once per receipt for unknown names only; new mappings inserted in the result transaction with `ON CONFLICT DO NOTHING`, the stored winner is used; an invalid category becomes OTHER without a mapping; a normalizer failure fails the receipt stage), manual receipt review (use cases `ReceiptDisplaying`, `ReceiptCorrecting`, `ReceiptDuplicateResolving`, one `ReceiptReviewService` in `application/receipt/service`; REST `/api/receipts` in `adapter/web/rest/receipt`; review dialog in `static/js/receipt-review.js`; `Receipt.correct/changeProduct/confirmDuplicate/dismissDuplicate` record `HEX_RECEIPTS.REVIEWED_AT`; a correction replaces header values and line items, re-validates and does not repeat the duplicate check; a category change upserts the reusable mapping via `ProductMappingRepository.saveOrReplace`; only a SUSPECTED receipt can be confirmed (CONFIRMED) or dismissed (UNIQUE); no events, no chat re-indexing), ICU4J sentence chunking (250 tokens, 40 overlap), Ollama/OpenAI embeddings, pgvector search, optional BM25 + RRF hybrid search, rule-based query classification (SPECIFIC / DOCUMENT_WIDE), LLM query rewriting, conversation memory, document-wide multi-window synthesis, REST + STOMP chat UI.

**Planned: [`docs/ROADMAP.md`](docs/ROADMAP.md).** Phases 1–3 are implemented (Phase 3 for receipts); Phases 4–6 are not. Phases: 1 multi-format ingestion (done: MIME detection, JPEG/PNG, extractor selection, shared OCR, image preprocessing) · 2 AI document classification / `DocumentType` (done) · 3 structured receipt extraction (done: extraction of merchant, date, items, quantities, prices, discounts, taxes and total into relational tables, validation of the extracted figures, duplicate detection, product normalization, categorization, reusable mappings and manual review of extracted receipts) · 4 SQL analytics · 5 Spring AI tool calling + MCP · 6 reports and notifications.
Don't describe or rely on roadmap capabilities as if they exist. When implementing one (only when asked), follow the roadmap's own constraints:
- Every upload remains a `Document`. Media type selects the extraction strategy, and document type selects the processing strategy.
- New processing complements the RAG pipeline. Existing PDF ingestion behaviour must not change.
- Structured data goes into relational tables (Liquibase). Financial calculations are done in SQL, never by an LLM or vector retrieval.
- Tools and MCP endpoints delegate to application use cases.
- A new media type needs: the supported-type setting (`DOCUMENT_SUPPORTED_MEDIA_TYPES`), the extension map in `LocalFileSystemDocumentStorage`, the upload checks in `static/js/validation.js` and the `accept` list in `templates/workspace.html` (both list PDF, JPEG and PNG), and a `TextExtractor` that declares it, using `OcrEngine` for OCR.

## Documentation
Documentation maintenance is part of every implementation task (feature, bug fix, refactoring, configuration or architectural change), with no separate request needed. Documentation describes the implemented behaviour, checked against the code, `application.yaml`, `.env.example`, the Compose files and the Dockerfile. Planned work appears only in `docs/ROADMAP.md` (and the README status table). Each fact has one owning document; others link to it. Authoring conventions: `.claude/rules/docs.md`.

For every change:
1. **Assess** which owning documents (map below) the diff makes stale, using the update triggers. Also search `README.md`, `docs/` and this file for every class, setting, event, table or endpoint name the change adds, renames or removes.
2. **Update** only what became stale: the affected sections, diagrams, configuration tables, feature list, limitations and roadmap status. Don't rewrite unaffected text, and don't copy a fact into a second document; link to its owner.
3. **Ship together:** documentation updates go into the same commit or pull request as the implementation.
4. **Verify** them as part of the implementation's verification (see Verification).
5. **Report** in the implementation summary (and the PR body) which documents were updated, or state "No documentation changes needed" with a one-line reason.

**Ownership map:**

| Document | Owns |
|---|---|
| `README.md` | Entry point: description, implemented key features (summary), tech stack, architecture overview, quick start, documentation index, status table, limitations summary |
| `docs/ARCHITECTURE.md` | Layers and packages, component diagram (every adapter and port), adapter selection, event-driven design overview |
| `docs/INGESTION.md` | Upload, media types, progress states, text extraction and OCR, image preprocessing steps, classification, processing by type, receipt extraction, chunking and indexing |
| `docs/RETRIEVAL-AND-CHAT.md` | Query classification and rewriting, vector/BM25/RRF retrieval, hybrid prerequisites, document-wide analysis, conversation memory |
| `docs/EVENT-DELIVERY.md` | Outbox, routing table (= `OUTBOX_ROUTED`), delivery semantics, transaction boundaries, dead-lettering, RabbitMQ persistence, queue migration, DLQ replay, stall recovery stages |
| `docs/CONFIGURATION.md` | Every setting and env var with default and its source, precedence, default differences, local vs. Compose, AI provider profiles, fixed settings, adapter selectors |
| `docs/DEPLOYMENT.md` | Compose services and overlays, GPU setup and verification, volumes, lifecycle commands |
| `docs/DEVELOPMENT.md` | Build, tests, CI, IDE run, host Tesseract, pre-release schema policy |
| `docs/ROADMAP.md`, `docs/RAG-EVALUATION.md`, `docs/OCR-PREPROCESSING.md` | Planned work and its status; regression suites; preprocessing measurements |

**Update triggers** (in the same change as the implementation):
- A capability, phase status or quick-start change → `README.md`. Otherwise the README is not extended; details go into the owning `docs/` file.
- A new or changed setting or default → `application.yaml` or code, `.env.example` and `docs/CONFIGURATION.md`, including any default difference and any local vs. Compose difference.
- A new event, a change to `OUTBOX_ROUTED` or a stage → `docs/INGESTION.md` and `docs/EVENT-DELIVERY.md`. A new progress state → the state table in `docs/INGESTION.md`.
- A new adapter or port → the component diagram and table in `docs/ARCHITECTURE.md` (and its selector in `docs/CONFIGURATION.md`).
- A Compose, volume or Dockerfile change → `docs/DEPLOYMENT.md`.
- A build, test, CI or local setup change → `docs/DEVELOPMENT.md`.
- A completed roadmap item → its checkbox in `docs/ROADMAP.md`, the README status table and features, and "Implemented vs planned" in this file.
- A bug fix that changes documented behaviour, or resolves a documented limitation or a linked defect issue → the owning section and its "Limitations" (and the README limitations summary); remove the issue reference once it is fixed.
- A refactoring that renames, moves or removes a documented class, package, setting, event, table or endpoint → every document that names it, including diagrams and code comments that point to docs.
- A removed capability → the README features, the owning document and its limitations.

## Verification
- `./mvnw verify` must pass.
- **Full PDF regression (R01–R07)** from `docs/RAG-EVALUATION.md`, using `samples/hexadocs_rag_test.pdf`: required for any change that can affect ingestion, retrieval or answer generation. That covers:
  - text extraction or OCR, chunking, embeddings or the embedding model
  - the vector store or BM25 schema, search, fusion or retrieval settings
  - query classification or rewriting, document classification, prompts, context building, `ChatService`
  - ingestion event wiring
  It stays mandatory when new document or media types are added. If you're unsure whether a change qualifies, run it.
- **Receipt suite** (development and held-out sets, behaviour checks) from `docs/RAG-EVALUATION.md`, using `samples/receipt_1.png` … `receipt_5.png`: additionally required for changes to how chat answers receipt questions (answering from structured receipt data, receipt summaries in the index) and to image OCR. Compare with its recorded baseline; never tune against the held-out set.
- **Targeted verification** for unrelated changes, such as web UI or REST mapping, a table outside the RAG path, documentation or logging: `./mvnw verify` plus a check aimed at the changed behaviour (an endpoint call, a startup log line, or read-only SQL).
- **Documentation check** (every change, see Documentation):
  - The diff is checked against the update triggers, and the updated statements are checked against the implementation.
  - No document still names a renamed or removed identifier.
  - When docs changed: every relative link and `#anchor` in `README.md` and `docs/*.md` resolves (GitHub heading slugs), and every changed Mermaid block is closed.
  - When settings changed: every variable in `.env.example`, every `${VAR}` in `application.yaml` and every `@Value` placeholder appears in `docs/CONFIGURATION.md` with a matching default.
  - The result is stated: the documents updated, or "No documentation changes needed" with the reason.
- New document types or media types: also verify with representative samples of that type (for example a clear and a low-quality JPEG/PNG receipt), and check that the ingestion job reaches COMPLETED or FAILED with a meaningful error.

### Local runtime verification
Applies to any check that starts the app, containers or model calls on the user's machine. It is hardware-independent: CPU-only deployments and external AI providers (OpenAI) are fully supported and need no GPU.
- **The user's deployment is theirs.** Use it as selected (Compose files, hardware overlay, AI provider). Without explicit approval, never recreate, restart, reconfigure or replace their containers, Compose selection, volumes, drivers or hardware settings, and never start a CPU-only variant in place of a GPU one. A plain `docker compose up -d` uses only the Compose files selected by `-f` or `COMPOSE_FILE` and recreates `ollama` on the base (CPU) image when no overlay is selected. Before any Compose command that creates or recreates containers, check what the configuration resolves to (`docker compose config --images`, `docker compose up -d --dry-run`). Never print the full `docker compose config` output, it contains secrets.
- **Isolation and ownership.** Run real-ingestion checks on isolated resources (own containers, ports, credentials and temp directories, with bounded timeouts and fail-fast scripts). The user's running Ollama is used for inference and embedding calls only. Stop only what you started (by container name or PID), then confirm that no containers, processes, ports or temp files are left.
- **GPU check.** Only when the verification needs the local model and GPU acceleration is expected (the user's selected Compose files include a GPU overlay, or they say so), run this lightweight check once, before the first AI-dependent step:
  1. The `ollama` startup log reports a GPU as the inference compute (not `library=cpu`).
  2. `docker exec ollama ollama ps` shows the model's `PROCESSOR` on the GPU (not `100% CPU`). Use a model that is already loaded, or one small request.
  If either fails, pause all AI-dependent verification and report it as a blocker (expected, found, evidence). Don't repair the hardware configuration without approval. A paused check is a skipped required check (see the `implement-github-issue` skill). Skip this check for CPU-only deployments, external providers and verification that makes no model calls.
- **Memory.** Check available RAM before and during expensive verification (model calls, application runs, builds). When less than 4 GB is available, pause the affected verification and report the blocker. Don't wait, poll or retry in a loop, and don't kill the user's processes to free memory.
- **Sequential.** Run resource-intensive steps one at a time: one application instance at a time, no ingestion run or build in parallel with model calls, and no instance left running once its check is done.

## Gotchas
- Changing the embedding model requires re-indexing. Changing dimensions also requires a `vector_store` migration (Liquibase param `embeddingDimensions`).
- Hybrid search needs ParadeDB, the Liquibase context `hybrid` (`HEXADOCS_LIQUIBASE_CONTEXTS=vector,hybrid`) and `RETRIEVAL_HYBRID_ENABLED=true`. All three are the defaults everywhere, and `VectorStoreConfigurationVerifier` (adapter/ai/vectorstore) fails the startup on a conflict between the embedding provider/model, `EMBEDDING_DIMENSIONS`, the `vector_store` column and hybrid retrieval (`docs/CONFIGURATION.md` → Startup checks). A model change with the same dimensions is not detected.
- Changing `EMBEDDING_DIMENSIONS` on an existing database fails in Liquibase with a checksum error on `006-create-vector-store.xml::001-create-vector-store`, because the changeset contains the dimension.
- Stored chunk content includes `EMBEDDING_DOCUMENT_PREFIX`. `lexical_content` strips only the literal `search_document: `.
- Vector metadata keys (`documentId`, `knowledgeBaseId`, `pageNumber`, `chunkOrder`, …) are string literals repeated across `VectorDocument`, `DefaultVectorDocumentFactory`, `ChatService`, `DefaultContextBuilder`, `Bm25Search`, `SpringAiPgVectorDocumentContentReader` and Liquibase `007`. Change them together.
- REST errors are RFC 9457 `ProblemDetail` responses (`application/problem+json`) produced by one `RestExceptionHandler` (`@RestControllerAdvice` extending `ResponseEntityExceptionHandler`, adapter/web/rest). `*NotFound` → 404, `ReceiptReviewConflict` → 409, `IllegalArgumentException` → 400, Spring MVC errors keep their framework status and headers (405, 413, missing params), anything else → 500 with a generic `detail`. There is still no `@Valid`; throw `IllegalArgumentException` or a domain `*NotFound` for client errors.
- Liquibase (pre-release policy, see `.claude/rules/persistence.md`): a change to an existing table goes into its original changeset, and new tables get new changesets.
  - This breaks checksum validation on existing local databases. Reconcile explicitly, with approval: matching DDL plus `MD5SUM = NULL` for exactly that changeset, in one transaction. Never bypass validation. Give the SQL in the PR or summary; it is not recorded in the docs.
  - Once released, changesets become immutable.
- On Linux, Tess4J 5.22 loads the system Tesseract (5.5) and Leptonica, and fails every OCR call with `UnsatisfiedLinkError` if Leptonica is too old. The Docker runtime is Ubuntu 26.04 for that reason. Keep the base image and the Tess4J version in step.
- Never read `.env`, `storage/` or `logs/`.
