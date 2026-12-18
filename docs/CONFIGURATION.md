# ⚙️ HexaDocs — Configuration

The single reference for every HexaDocs setting: how values are resolved, where defaults come from, and what each setting does.

[← Back to the README](../README.md)

## Contents

- [How configuration is resolved](#how-configuration-is-resolved)
- [Local run vs. Docker Compose](#local-run-vs-docker-compose)
- [Default differences between sources](#default-differences-between-sources)
- [AI provider profiles](#ai-provider-profiles)
- [Startup checks](#startup-checks)
- [Environment variables](#environment-variables)
- [Fixed settings without an environment variable](#fixed-settings-without-an-environment-variable)
- [Adapter selectors](#adapter-selectors)

## How configuration is resolved

Every setting is a Spring property in `src/main/resources/application.yaml`. Most are written as `${ENV_VAR:default}`: the environment variable wins, and the default after the colon applies only when the variable is absent. The Dockerfile sets one variable for the container (`TESSDATA_PREFIX`).

**Spring Boot** (the application, wherever it runs) resolves a property in this order, highest first:

1. Command-line arguments (`--adapter.ai.chat.model=…`)
2. Java system properties (`-D…`)
3. OS environment variables. Besides the `${…}` placeholders, relaxed binding lets an environment variable override any property directly, for example `ADAPTER_AI_CHAT_TEMPERATURE` for `adapter.ai.chat.temperature`.
4. `application.yaml` outside the jar (`./application.yaml`, `./config/application.yaml`), then the packaged `application.yaml`

Spring Boot does **not** read `.env`. A variable that is set but empty (`OPENAI_API_KEY=`) counts as set: the placeholder resolves to the empty string, not to its default.

**Docker Compose** (`docker-compose.yaml`) uses `.env` in two ways:

- **Interpolation** of `${VAR}` and `${VAR:-default}` in the Compose files. The value comes from the shell environment first, then from `.env`, then from the `:-default` in the Compose file. Inspect the result with `docker compose config`.
- **Container environment** of the `app` service. Its `environment:` entries override `env_file: .env`, which overrides the image's `ENV` (the Dockerfile sets `TESSDATA_PREFIX`). The `environment:` block pins the container hosts and ports (`POSTGRES_HOST=postgres`, `POSTGRES_PORT=5432`, `RABBITMQ_HOST=rabbitmq`, `RABBITMQ_PORT=5672`, `OLLAMA_BASE_URL=http://ollama:11434`) and passes the chat provider and models, the embedding provider and dimensions and `DOCUMENT_STORAGE_PATH`. `EMBEDDING_MODEL` is deliberately not pinned there, so the selected provider's default model applies unless `.env` sets one. Every other variable reaches the app only through `env_file: .env`.

Copy `.env.example` to `.env` before the first start (`POSTGRES_PASSWORD` has no default anywhere else) and restart the affected containers after a change. Keep API keys in `.env` and never commit it.

> **Warning:** don't add `TESSDATA_PREFIX` to `.env` for an IDE run. Through `env_file` it would also replace the image's language-data path inside the container and break OCR there.

## Local run vs. Docker Compose

Running `HexaDocsApplication` from the IDE (infrastructure in Compose, see [Development](DEVELOPMENT.md#running-from-the-ide)) differs from the full Compose stack:

| Setting or prerequisite | Local run (IDE) | Docker Compose (`app` service) |
|---|---|---|
| How `.env` is loaded | Not at all. Put the values into the run configuration's environment variables, otherwise the `application.yaml` defaults apply | `env_file: .env`, overridden by `environment:` |
| `POSTGRES_HOST` / `POSTGRES_PORT` | `localhost` / `5342` (the published host port) | `postgres` / `5432` |
| `RABBITMQ_HOST` / `RABBITMQ_PORT` | `localhost` / `5672` | `rabbitmq` / `5672` |
| `OLLAMA_BASE_URL` | `http://localhost:11434` | `http://ollama:11434` |
| `TESSDATA_PREFIX` | Must point to the host's `tessdata` directory; otherwise `${user.home}/tessdata` | `/usr/share/tesseract-ocr/5/tessdata` (Dockerfile `ENV`) |
| Tesseract | Native installation on the host ([Development](DEVELOPMENT.md#tesseract-ocr-on-the-host)) | Installed in the image (`eng` and `hun` language data) |
| `DOCUMENT_STORAGE_PATH` | `/storage/documents`, resolved on the host (on Windows: the root of the current drive) | `/storage/documents` on the `documents_data` volume |
| Log files | `logs/` relative to the working directory | `/app/logs` inside the container, not on a volume |
| Model provisioning | Pull the models yourself (`ollama pull …`) unless the Compose `ollama-init` service has done it | `ollama-init` pulls the configured models before the app starts |
| Liquibase contexts, hybrid retrieval, rewriter model | The same defaults as Compose (`vector,hybrid`, hybrid on, the chat model), so a run without the `.env` values behaves like Compose with `.env.example` | From `.env` through `env_file`, otherwise the same defaults |

## Default differences between sources

The same setting can have different values in `application.yaml` (or code), `.env.example` and `docker-compose.yaml`. The effective value is the one from the highest source that sets it ([precedence](#how-configuration-is-resolved)).

The AI and retrieval defaults are the same everywhere, so an IDE run without the `.env` values and Compose with a `.env` copied from `.env.example` start the same setup: chat, rewriter, classifier, receipt extractor and product normalizer on `qwen2.5:14b`, embeddings on `nomic-embed-text` (768 dimensions), hybrid retrieval on and the Liquibase contexts `vector,hybrid`. The rewriter, classifier, extractor and normalizer models follow `CHAT_MODEL` unless set. `EMBEDDING_MODEL` has no shared default: each provider has its own (`nomic-embed-text` for Ollama, `text-embedding-3-small` for OpenAI), and Compose does not pin one. The differences that remain are intentional:

| Setting | `application.yaml` / code | `.env.example` | `docker-compose.yaml` / Dockerfile | Effect |
|---|---|---|---|---|
| `TESSDATA_PREFIX` | `${user.home}/tessdata` (`tesseract.datapath`) | – | `/usr/share/tesseract-ocr/5/tessdata` (Dockerfile `ENV`) | The OCR adapter reads the `TESSDATA_PREFIX` environment variable first, then `tesseract.datapath` |
| `POSTGRES_PORT` | `5342` | `5342` | Published as `${POSTGRES_PORT:-5342}:5432`; the app container gets `5432` | The same variable is the host port for the IDE run and the published port in Compose |
| `POSTGRES_PASSWORD` | none | `hexagonal123` | `${POSTGRES_PASSWORD}` (no default) | Must be set, otherwise the data source has no password and the Postgres container does not initialize |
| `RABBITMQ_USER` / `RABBITMQ_PASSWORD` | `guest` / `guest` | `guest` / `guest` | `${RABBITMQ_USER}` / `${RABBITMQ_PASSWORD}` (no default) for both the broker and the app | Without them in `.env`, Compose passes empty values to both containers |
| `DOCUMENT_CLASSIFIER_MODEL`, `RECEIPT_EXTRACTOR_MODEL`, `PRODUCT_NORMALIZER_MODEL` | `CHAT_MODEL` | `qwen2.5:14b` (set explicitly) | `${…:-${CHAT_MODEL:-qwen2.5:14b}}` | With a copied `.env`, changing `CHAT_MODEL` alone leaves all three at `qwen2.5:14b` |

## AI provider profiles

Answer generation, query rewriting, document classification, receipt extraction and product normalization all use the chat provider (`CHAT_PROVIDER`). Embeddings use their own provider (`EMBEDDING_PROVIDER`). Both accept `ollama` or `openai`; `ollama-init` rejects any other value.

| Provider | Answer generation | Query rewriting | Document classification | Receipt extraction | Embeddings |
|---|---|---|---|---|---|
| Ollama | Supported | Supported | Supported | Supported | Supported |
| OpenAI | Supported | Supported | Supported | Supported | Supported |

### Local (recommended)

```dotenv
CHAT_PROVIDER=ollama
CHAT_MODEL=qwen2.5:14b
QUERY_REWRITER_MODEL=qwen2.5:14b
EMBEDDING_PROVIDER=ollama
EMBEDDING_MODEL=nomic-embed-text
EMBEDDING_DIMENSIONS=768
EMBEDDING_DOCUMENT_PREFIX="search_document: "
EMBEDDING_QUERY_PREFIX="search_query: "
```

Using one chat model for every chat task avoids model eviction and reloading on GPUs with limited VRAM ([model memory](DEPLOYMENT.md#model-memory-and-performance)). Separate models stay configurable, for example `mistral` for query rewriting when memory allows. In Compose, `ollama-init` pulls every distinct Ollama model configured; models used only through OpenAI are not downloaded.

### OpenAI chat with local embeddings

```dotenv
CHAT_PROVIDER=openai
CHAT_MODEL=gpt-4.1-mini
QUERY_REWRITER_MODEL=gpt-4.1-mini
OPENAI_API_KEY=your-api-key
EMBEDDING_PROVIDER=ollama
EMBEDDING_MODEL=nomic-embed-text
EMBEDDING_DIMENSIONS=768
EMBEDDING_DOCUMENT_PREFIX="search_document: "
EMBEDDING_QUERY_PREFIX="search_query: "
```

Indexing stays local, and existing vectors stay valid as long as the embedding model and prefixes are unchanged. Set `DOCUMENT_CLASSIFIER_MODEL`, `RECEIPT_EXTRACTOR_MODEL` and `PRODUCT_NORMALIZER_MODEL` too when `.env` names them, otherwise they keep their Ollama model name.

### OpenAI chat and embeddings

Replace the embedding settings above with:

```dotenv
EMBEDDING_PROVIDER=openai
EMBEDDING_MODEL=text-embedding-3-small
EMBEDDING_DIMENSIONS=1536
EMBEDDING_DOCUMENT_PREFIX=""
EMBEDDING_QUERY_PREFIX=""
```

> **Embedding compatibility:** changing the embedding model requires re-embedding existing documents, even if the dimensions match. Changing the dimensions also requires a matching `vector_store` schema (the Liquibase parameter `embeddingDimensions` comes from `EMBEDDING_DIMENSIONS`). Updating environment variables alone does not migrate existing vectors. Preserve existing data before making schema changes. Conflicting combinations are rejected at startup ([startup checks](#startup-checks)), except a model change with the same dimensions, which only you can notice.

OpenAI requires internet access, an [API key](https://platform.openai.com/api-keys), and API billing or credits, which are separate from ChatGPT subscriptions.

> **Privacy:** cloud chat requests may include retrieved document excerpts, extracted document and receipt text, printed product names with the merchant, questions and conversation history. Cloud embedding requests transmit document chunks and search queries. Use Ollama for both providers when AI processing must remain local.

## Startup checks

After the Liquibase migration and before the first message is processed, HexaDocs checks that the embedding and retrieval settings fit each other and the `vector_store` schema (`VectorStoreConfigurationVerifier`). A conflict stops the startup with one message per conflict, naming the settings involved and the fix, instead of failing every ingestion job or question later with a database error.

| Conflict | Startup result |
|---|---|
| `EMBEDDING_DIMENSIONS` differs from the size of the `vector_store.embedding` column | Error. Set the dimension of the column, or re-create the table for the new size and re-index |
| The embedding model produces another vector size than `EMBEDDING_DIMENSIONS` (for example only `EMBEDDING_PROVIDER=openai` is set, which gives 1,536 dimensions against the default 768) | Error. Set `EMBEDDING_DIMENSIONS` and the matching column, or choose another model |
| `RETRIEVAL_HYBRID_ENABLED=true` without the `pg_search` extension (a plain PostgreSQL) | Error. Use the ParadeDB image, or set `RETRIEVAL_HYBRID_ENABLED=false` and `HEXADOCS_LIQUIBASE_CONTEXTS=vector` |
| `RETRIEVAL_HYBRID_ENABLED=true` without the BM25 schema (`vector_store.lexical_content`, Liquibase context `hybrid`) | Error. Add `hybrid` to `HEXADOCS_LIQUIBASE_CONTEXTS`, or set `RETRIEVAL_HYBRID_ENABLED=false` |
| `EMBEDDING_DIMENSIONS` changed on a database whose `vector_store` was created with another value | Liquibase stops first with a checksum validation error on `006-create-vector-store.xml::001-create-vector-store`, because the changeset contains the dimension. Restore the previous value, or re-create `vector_store` and re-index |

Warnings only (logged, the application starts):

- The embedding model's vector size could not be determined, because the embedding provider is unreachable at startup (or the API key is missing). The comparison with `EMBEDDING_DIMENSIONS` is skipped, so a provider switch is then caught only when vectors are written. The model's size comes from a built-in table or one probe embedding call.
- `EMBEDDING_PROVIDER=openai` with the `nomic-embed-text` prefixes. Set `EMBEDDING_DOCUMENT_PREFIX` and `EMBEDDING_QUERY_PREFIX` to empty values.
- A document prefix other than `search_document: ` with hybrid retrieval. `lexical_content` strips only that literal prefix, so yours becomes part of the lexical index.

Not detected: a model change that keeps the dimensions (for example another 768-dimension model). Existing vectors then no longer match the query embeddings and retrieval quality degrades silently. Re-index the documents after every embedding model change. The effective embedding model, dimensions and retrieval strategy are logged at startup (`Embedding: …`, `Retrieval: strategy=…`).

## Environment variables

**Source** names where the default is defined: `yaml` = `application.yaml`, `code` = a Java `@Value` default, `Dockerfile` = the image `ENV`, `Compose` = used only by `docker-compose.yaml`. Differences from `.env.example` and Compose are listed [above](#default-differences-between-sources).

### Database

| Variable | Default | Source | Description |
|---|---|---|---|
| `POSTGRES_HOST` | `localhost` | yaml | PostgreSQL host |
| `POSTGRES_PORT` | `5342` | yaml | PostgreSQL port (Compose also publishes the container's 5432 on this host port) |
| `POSTGRES_DB` | `hexadocsdb` | yaml | Database name |
| `POSTGRES_USER` | `root` | yaml | Database user |
| `POSTGRES_PASSWORD` | none | yaml | Database password. Required |
| `HEXADOCS_LIQUIBASE_CONTEXTS` | `vector,hybrid` | yaml (`persistence.liquibase.contexts`) | Liquibase contexts. Changesets without a context (all tables and the pgvector schema) always run; no changeset uses `vector`. `hybrid` creates the ParadeDB BM25 schema (`007`) that hybrid retrieval needs. Without it, set `RETRIEVAL_HYBRID_ENABLED=false` ([startup checks](#startup-checks)) |

### Messaging

| Variable | Default | Source | Description |
|---|---|---|---|
| `RABBITMQ_HOST` | `localhost` | yaml | RabbitMQ host |
| `RABBITMQ_PORT` | `5672` | yaml | RabbitMQ AMQP port (Compose also publishes it on this host port) |
| `RABBITMQ_USER` | `guest` | yaml | RabbitMQ user (Compose also creates it in the broker) |
| `RABBITMQ_PASSWORD` | `guest` | yaml | RabbitMQ password |
| `RABBITMQ_DEAD_LETTER_EXCHANGE` | `messages.dlx` | yaml | Dead-letter exchange of `messages.queue` |
| `RABBITMQ_DEAD_LETTER_QUEUE` | `messages.dlq` | yaml | Queue that keeps dead-lettered messages |

### Transactional outbox

ISO-8601 durations. Behaviour: [Event Delivery](EVENT-DELIVERY.md#transactional-outbox).

| Variable | Default | Source | Description |
|---|---|---|---|
| `OUTBOX_POLL_INTERVAL` | `PT1S` | yaml | Delay between relay runs |
| `OUTBOX_BATCH_SIZE` | `50` | yaml | Maximum rows claimed per run |
| `OUTBOX_CONFIRM_TIMEOUT` | `PT5S` | yaml | Maximum wait for a publisher confirm |
| `OUTBOX_BACKOFF_INITIAL_DELAY` | `PT2S` | yaml | Delay after the first failed attempt |
| `OUTBOX_BACKOFF_MULTIPLIER` | `2.0` | yaml | Growth factor per further attempt |
| `OUTBOX_BACKOFF_MAX_DELAY` | `PT5M` | yaml | Upper bound of the retry delay |
| `OUTBOX_CLEANUP_INTERVAL` | `PT1H` | yaml | Delay between cleanup runs |
| `OUTBOX_RETENTION` | `P7D` | yaml | Age after which published rows are deleted. Pending rows are never deleted |

### Stalled job recovery

Behaviour and limitations: [Event Delivery](EVENT-DELIVERY.md#stalled-job-recovery).

| Variable | Default | Source | Description |
|---|---|---|---|
| `INGESTION_STALL_THRESHOLD` | `PT30M` | yaml | Time without a job state change after which an unfinished job is stalled. Keep it above the longest normal stage duration, including queue wait |
| `INGESTION_RECOVERY_SCAN_INTERVAL` | `PT1M` | yaml | Delay between recovery runs (also the initial delay) |
| `INGESTION_RECOVERY_MAX_ATTEMPTS` | `3` | yaml | Re-drives per job before a stalled job is failed (at least 1) |

### AI providers and chat

| Variable | Default | Source | Description |
|---|---|---|---|
| `CHAT_PROVIDER` | `ollama` | yaml | Chat provider for answers, query rewriting, document classification, receipt extraction and product normalization: `ollama` or `openai` |
| `CHAT_MODEL` | `qwen2.5:14b` | yaml | Answer generation model, and the default of the classifier, extractor and normalizer models |
| `CHAT_TEMPERATURE` | `0.0` | yaml | Sampling temperature of answer generation |
| `CHAT_MAX_TOKENS` | `1024` | yaml | Output token limit of answer generation |
| `OLLAMA_BASE_URL` | `http://localhost:11434` | yaml | Ollama API URL |
| `OPENAI_API_KEY` | empty | yaml | OpenAI API key. Required when either provider is `openai` |
| `OLLAMA_KEEP_ALIVE` | `10m` | Compose | How long Ollama keeps an idle model loaded (`ollama` container) |
| `OLLAMA_NUM_PARALLEL` | `1` | Compose | Parallel requests per loaded model (`ollama` container) |
| `OLLAMA_CONTEXT_LENGTH` | `8192` | Compose | Default context length of Ollama models (`ollama` container) |

### Embeddings

| Variable | Default | Source | Description |
|---|---|---|---|
| `EMBEDDING_PROVIDER` | `ollama` | yaml | Embedding provider: `ollama` or `openai` |
| `EMBEDDING_MODEL` | `nomic-embed-text` (Ollama), `text-embedding-3-small` (OpenAI) | yaml | Embedding model of the selected provider (`spring.ai.<provider>.embedding.model`); the logged model is the one in use. Changing it requires re-indexing, and its vector size must match `EMBEDDING_DIMENSIONS` ([startup checks](#startup-checks)) |
| `EMBEDDING_DIMENSIONS` | `768` | yaml | Vector dimensions of `vector_store`; must match the model and the existing column. Applied only when the table is created, and checked at every startup ([startup checks](#startup-checks)) |
| `EMBEDDING_DOCUMENT_PREFIX` | `search_document: ` | yaml | Prefix added to every chunk before embedding (stored with the chunk content) |
| `EMBEDDING_QUERY_PREFIX` | `search_query: ` | yaml | Prefix added to every search query before embedding |

### Retrieval

Behaviour: [Retrieval and Chat](RETRIEVAL-AND-CHAT.md#retrieval).

| Variable | Default | Source | Description |
|---|---|---|---|
| `RETRIEVAL_TOP_K` | `5` | yaml | Chunks used as context for a specific question (positive) |
| `RETRIEVAL_SIMILARITY_THRESHOLD` | `0.50` | yaml | Minimum vector similarity (0–1) |
| `RETRIEVAL_HYBRID_ENABLED` | `true` | yaml | `true` combines vector and BM25 search with RRF. Needs ParadeDB and the `hybrid` Liquibase context, checked at startup ([startup checks](#startup-checks)). `false` searches by vector only |
| `RETRIEVAL_CANDIDATE_TOP_K` | `25` | yaml | Candidates per search before fusion (at least `RETRIEVAL_TOP_K`) |
| `RETRIEVAL_RRF_RANK_CONSTANT` | `60` | yaml | RRF rank constant `k` in `1/(k+rank)` (positive) |

### Query rewriting

| Variable | Default | Source | Description |
|---|---|---|---|
| `QUERY_REWRITER_MODEL` | `CHAT_MODEL` (`qwen2.5:14b`) | yaml | Chat model that turns follow-up questions into standalone questions. One model for every chat task avoids model reloading |
| `QUERY_REWRITER_TEMPERATURE` | `0.0` | yaml | Sampling temperature |
| `QUERY_REWRITER_MAX_TOKENS` | `96` | yaml | Output token limit |
| `QUERY_REWRITER_MAX_QUERY_LENGTH` | `300` | yaml | Longest accepted rewritten question; longer output falls back to the original question |
| `QUERY_REWRITER_MAX_ADDITIONAL_CHARACTERS` | `100` | yaml | Largest accepted growth over the original question; more falls back to the original question |

### Document classification

Behaviour: [Ingestion](INGESTION.md#document-classification).

| Variable | Default | Source | Description |
|---|---|---|---|
| `DOCUMENT_CLASSIFIER_MODEL` | `CHAT_MODEL` | yaml | Chat model used for classification. Compose pulls it through Ollama when it differs from the other chat models |
| `DOCUMENT_CLASSIFIER_TEMPERATURE` | `0.0` | yaml | Sampling temperature (not negative) |
| `DOCUMENT_CLASSIFIER_MAX_TOKENS` | `8` | yaml | Output token limit; the answer is a single word |
| `DOCUMENT_CLASSIFIER_MAX_INPUT_CHARACTERS` | `4000` | yaml | Leading characters of the extracted text sent to the model |

### Receipt extraction

Behaviour: [Ingestion](INGESTION.md#receipt-extraction).

| Variable | Default | Source | Description |
|---|---|---|---|
| `RECEIPT_EXTRACTOR_MODEL` | `CHAT_MODEL` | yaml | Chat model used for extraction. Compose pulls it through Ollama when it differs from the other chat models |
| `RECEIPT_EXTRACTOR_TEMPERATURE` | `0.0` | yaml | Sampling temperature (not negative) |
| `RECEIPT_EXTRACTOR_MAX_TOKENS` | `2048` | yaml | Output token limit for the JSON answer |
| `RECEIPT_EXTRACTOR_MAX_INPUT_CHARACTERS` | `8000` | yaml | Longest receipt text sent to the model; longer receipts fail instead of being cut |
| `RECEIPT_INDEXING_ENABLED` | `true` | yaml | Also index receipts for chat. When `false`, a receipt's job completes once its structured data is stored |
| `RECEIPT_VALIDATION_ROUNDING_TOLERANCE` | `0.01` | yaml | Largest absolute difference, in units of the receipt's currency, that still counts as rounding when [receipt validation](INGESTION.md#receipt-validation) reconciles line totals, adjustments, taxes and the total. The same number applies to every currency, whatever its decimal places, and the comparison is inclusive. Not negative: a negative value fails the startup |

### Product normalization

Behaviour: [Ingestion](INGESTION.md#product-normalization-and-categorization).

| Variable | Default | Source | Description |
|---|---|---|---|
| `PRODUCT_NORMALIZER_MODEL` | `CHAT_MODEL` | yaml | Chat model that normalizes and categorizes printed product names without a stored mapping. Compose pulls it through Ollama when it differs from the other chat models |
| `PRODUCT_NORMALIZER_TEMPERATURE` | `0.0` | yaml | Sampling temperature (not negative) |
| `PRODUCT_NORMALIZER_MAX_TOKENS` | `4096` | yaml | Output token limit for the JSON answer covering all unknown names of one receipt (positive) |

### Upload and storage

Behaviour: [Ingestion](INGESTION.md#upload).

| Variable | Default | Source | Description |
|---|---|---|---|
| `DOCUMENT_SUPPORTED_MEDIA_TYPES` | `application/pdf,image/jpeg,image/png` | yaml | Comma-separated media types accepted on upload, detected from the content. Others are rejected with HTTP 415 |
| `DOCUMENT_STORAGE_PATH` | `/storage/documents` | yaml | Root directory of stored uploads (the `documents_data` volume in Compose) |
| `DOCUMENT_STORAGE_SWEEP_ENABLED` | `true` | yaml | Enables the orphan sweep |
| `DOCUMENT_STORAGE_SWEEP_INTERVAL` | `PT1H` | yaml | Time between sweeps (also the initial delay) |
| `DOCUMENT_STORAGE_SWEEP_GRACE_PERIOD` | `PT1H` | yaml | Minimum age before an orphan is removed; must exceed the longest upload transaction |

### OCR and image preprocessing

Behaviour: [Ingestion](INGESTION.md#image-preprocessing). Measurements: [OCR Preprocessing](OCR-PREPROCESSING.md).

| Variable | Default | Source | Description |
|---|---|---|---|
| `TESSDATA_PREFIX` | `${user.home}/tessdata` | yaml (`tesseract.datapath`); Dockerfile `/usr/share/tesseract-ocr/5/tessdata` | Directory with the `.traineddata` files. Read directly from the environment first |
| `TESSERACT_LANGUAGE` | `eng+hun` | yaml | Tesseract languages; their language data must be installed |
| `IMAGE_PREPROCESSING_ENABLED` | `true` | yaml | Runs the preprocessing at all. `false` recognizes the decoded image as is |
| `IMAGE_PREPROCESSING_ORIENTATION` | `true` | yaml | Applies the JPEG EXIF orientation |
| `IMAGE_PREPROCESSING_BACKGROUND_NORMALIZATION` | `true` | yaml | Flattens shadows and uneven lighting |
| `IMAGE_PREPROCESSING_TARGET_TEXT_HEIGHT` | `24` | yaml | Median text height in pixels that small text is upscaled to. `0` disables upscaling |
| `IMAGE_PREPROCESSING_MAX_SCALE` | `4.0` | yaml | Largest upscaling factor |
| `IMAGE_PREPROCESSING_MAX_PIXELS` | `30000000` | yaml | Largest pixel count of an upscaled image |
| `IMAGE_PREPROCESSING_DESKEW_MAX_ANGLE` | `15` | yaml | Largest skew in degrees that is detected and corrected (at most 45). `0` disables deskewing |

## Fixed settings without an environment variable

These are set in `application.yaml` or in code and have no `${…}` placeholder. Properties in `application.yaml` can still be overridden by [relaxed binding](#how-configuration-is-resolved); code constants cannot.

| Setting | Value | Where | Meaning |
|---|---|---|---|
| `messaging.rabbit.exchange` | `messages.exchange` | yaml | Topic exchange for all messages (routing key `messages`) |
| `messaging.rabbit.queue` | `messages.queue` | yaml | The single message queue |
| `messaging.rabbit.retry.max-attempts` | `3` | yaml | Listener attempts in all before a message is dead-lettered |
| Listener retry backoff | 2 s, ×2, at most 10 s | code (`RabbitMqMessagingConfiguration`) | Delay between listener attempts |
| `spring.rabbitmq.publisher-confirm-type`, `publisher-returns`, `template.mandatory` | `correlated`, `true`, `true` | yaml | Publisher confirms and returns used by the outbox relay |
| `spring.servlet.multipart.max-file-size`, `max-request-size` | `50MB` | yaml | Upload size limit |
| `tesseract.ocr.page-seg-mode` | `1` | yaml | Automatic page segmentation with orientation and script detection |
| `tesseract.ocr.engine-mode` | `1` | yaml | LSTM engine |
| `tesseract.ocr.dpi` | `300` | yaml | Declared but not read by the code. PDF pages are rendered for OCR at a fixed 300 DPI (`HybridPdfTextExtractor`) |
| PDF text-layer check | at least 50 alphanumeric characters, at most 2% replacement characters | code (`HybridPdfTextExtractor`) | Below that, a page is OCR-ed |
| Largest image | 50 million pixels | code (`OcrImageTextExtractor`) | Larger images fail |
| Chunking | 250 tokens, 40 overlap | code (`NlpTextChunker`) | Chunk size and overlap |
| Context window | 8,000 characters | code (`DefaultContextBuilder`) | Size of one context window |
| Indexing batch | 20 chunks | code (`DocumentVectorIndexer`) | Chunks embedded and stored per batch |
| Recovery batch | 50 jobs | code (`StalledIngestionJobRecoveryService`) | Stalled jobs claimed per recovery run |
| Query rewriter history | 6 messages | code (`ChatService`) | Most recent conversation messages sent to the rewriter |
| `spring.ai.vectorstore.pgvector.*` | table `public.vector_store`, HNSW index, cosine distance, `initialize-schema: false` | yaml | The schema belongs to Liquibase (`006`, `007`) |
| `spring.ai.session.repository.jdbc.initialize-schema` | `always` | yaml | Spring AI creates its conversation memory tables |
| `spring.jpa.properties.hibernate.hbm2ddl.auto` | `validate` | yaml | Entities must match the Liquibase schema |
| `spring.ai.model.image`, `moderation`, `audio.*` | `none` | yaml | Unused Spring AI model types are disabled |
| `logging.level` | root `INFO`; `io.github.hirannor.hexadocs` `DEBUG`; `SpringAiQueryRewriter` `TRACE`; `org.springframework.ai` `DEBUG`; `org.springframework.jdbc.datasource.init` `DEBUG` | yaml | Log levels |
| `logging.file.path` | `logs` | yaml | Log directory, relative to the working directory (`/app/logs` in the container). `logback-spring.xml` writes `hexa-docs.log`, rolled daily, kept 30 days, at most 3 GB |

## Adapter selectors

Every adapter is activated by a selector under `adapter:` in `application.yaml` ([Architecture](ARCHITECTURE.md#adapter-selection)). Each selector has exactly one implementation today. The web adapters (REST, WebSocket, GUI) have no selector and are always active.

| Selector | Value | Adapter | Notes |
|---|---|---|---|
| `adapter.persistence` | `spring-data-jpa` | JPA persistence, Liquibase, transactional outbox storage | Provides the `OutboxRepository` the messaging adapter needs |
| `adapter.messaging` | `rabbitmq` | RabbitMQ publisher, listener, outbox relay and cleanup | Needs `adapter.persistence` |
| `adapter.detection` | `tika` | Content-based media type detection | |
| `adapter.ai.provider` | `spring-ai` | Chat, embeddings, vector and BM25 search, conversation memory, query rewriter, document classifier, receipt extractor, product normalizer | Providers are chosen with `CHAT_PROVIDER` and `EMBEDDING_PROVIDER` |
| `adapter.classification.query-classifier` | `rule-based` | Query classification (specific vs. document-wide) | |
| `adapter.extraction` | `hybrid-pdf-text-extractor` | PDF text layer with per-page OCR fallback | Needs `adapter.ocr` |
| `adapter.image-extraction` | `ocr-image-text-extractor` | JPEG and PNG preprocessing and OCR | Needs `adapter.ocr` |
| `adapter.ocr` | `tesseract` | Shared OCR engine (`OcrEngine`) | |
| `adapter.chunking` | `nlp` | ICU4J sentence chunking with JTokkit token counts | |
| `adapter.file` | `local-file-system-storage` | Local file storage and orphan sweep support | |
