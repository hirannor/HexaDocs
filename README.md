# 📚 HexaDocs

[![CI](https://github.com/hirannor/HexaDocs/actions/workflows/ci.yaml/badge.svg?branch=main)](https://github.com/hirannor/HexaDocs/actions/workflows/ci.yaml)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](https://opensource.org/licenses/MIT)
[![Commons Clause](https://img.shields.io/badge/Commons-Clause-red.svg)](https://commonsclause.com/)

A **domain-driven, event-driven document intelligence system** built with **Hexagonal Architecture**, designed to support semantic document ingestion, embedding, hybrid retrieval, and AI-powered question answering using Retrieval-Augmented Generation (RAG).

---

## 🚀 Overview

HexaDocs transforms documents into searchable knowledge bases that users can interact with through natural language conversations.

The system combines document processing, semantic and lexical search, and configurable local or cloud-hosted large language models to provide context-aware answers grounded in uploaded documents.

HexaDocs is designed around clean architecture principles, strong domain modeling, asynchronous event-driven workflows, and interchangeable infrastructure components.

![HexaDocs application](images/app.png)

---

## 🧩 Core Capabilities

### 📄 Document Ingestion

- PDF, JPEG and PNG document upload and processing (an image is one OCR page)
- Image preprocessing before OCR: EXIF orientation, background normalization against shadows, upscaling of small text and deskewing
- Content-based media type detection: the type is detected from the file signature (Apache Tika), not from the client `Content-Type` or the file name
- Hybrid text extraction using Apache PDFBox and Tesseract OCR
- Page-level OCR fallback for missing or corrupted text layers
- Text extractor selected by the document's recorded media type (a PDF extractor for `application/pdf` and an image extractor for `image/jpeg` and `image/png`), with OCR provided by one shared component
- AI document classification after text extraction: the chat model classifies each document as `GENERAL` or `RECEIPT` from its extracted text, and the type is recorded on the document (`HEX_DOCUMENTS.DOCUMENT_TYPE`). Invalid or uncertain model output falls back to `GENERAL`
- Processing selected by document type: one processing strategy per type. `GENERAL` documents are chunked and indexed as before. `RECEIPT` documents take a separate receipt branch
- Structured receipt extraction: the chat model copies a receipt's printed values (merchant, purchase date and time, currency, line items with quantity, unit price, discount and line total, adjustments, taxes and the total) into relational tables (`HEX_RECEIPTS` and its item, adjustment and tax tables). Values that are not printed stay empty; nothing is calculated. Receipts are then also indexed for chat, unless `RECEIPT_INDEXING_ENABLED=false`
- NLP-based semantic chunking
- Token-aware chunk sizing and overlap
- Asynchronous document processing

### 🧠 Embeddings

- Configurable embedding generation using Ollama or OpenAI
- Vector persistence using PostgreSQL and pgvector
- Knowledge Base-specific document indexing

### 🔎 Semantic and Hybrid Search

- Query embedding generation
- Vector similarity search using pgvector
- BM25 lexical search using ParadeDB
- Hybrid retrieval using Reciprocal Rank Fusion (RRF)
- Configurable vector-only or hybrid retrieval
- Knowledge Base-scoped retrieval
- Configurable retrieval parameters
- Source-aware context construction

### 💬 Conversational AI

- Retrieval-Augmented Generation (RAG)
- Conversation memory
- Context-aware follow-up questions
- Standalone query rewriting
- Document-grounded answers
- Source references
- Handling of questions that cannot be answered from the available documents

### 📑 Document-Wide Analysis

- Rule-based query classification
- Document-wide summarization and analysis
- Context window partitioning
- Multi-window evidence extraction and synthesis
- Single-window processing optimization

### ⚡ Event-Driven Processing

- RabbitMQ-based asynchronous messaging
- Transactional outbox for ingestion events: an event is stored in the same database transaction as the change
  that produces it and relayed to RabbitMQ with publisher confirms, so it is never sent for a rolled-back change and
  never lost for a committed one (see [Event Delivery](#-event-delivery))
- Dead-letter queue: messages that still fail after the listener retries, and messages that cannot be converted,
  are kept in `messages.dlq` with their headers instead of being discarded (see [Dead-Letter Handling](#dead-letter-handling))
- Stalled ingestion job recovery: a job without progress for longer than a configurable threshold is re-driven from
  its current stage, and failed with a meaningful error after a bounded number of attempts (see
  [Stalled Job Recovery](#stalled-job-recovery))
- Decoupled document ingestion and embedding workflows
- Event-driven communication between processing stages
- Idempotent ingestion consumers: redelivered events never create a second job per document, re-run a finished
  job or change its final status, and re-indexing replaces a document's vectors (deterministic vector ids) and
  removes obsolete chunks

### 🔒 Local and Cloud Processing

- Locally hosted AI models through Ollama
- Optional cloud AI integration through the OpenAI API
- Independent selection of chat and embedding providers
- Local document storage
- Fully local embedding generation and inference when using Ollama
- No external AI API required for the default configuration

---

## 🏗️ Architecture

HexaDocs follows **Hexagonal Architecture (Ports and Adapters)** combined with **Domain-Driven Design (DDD)**.

The architecture separates business logic from infrastructure concerns, allowing external technologies to be replaced without modifying the core application logic.

| Package | Responsibility |
|---|---|
| `domain` | Domain models, aggregates, value objects, business rules, and repository abstractions |
| `application` | Use cases, application services, ports, and business workflow orchestration |
| `adapter` | Inbound and outbound implementations connecting the application core to external technologies |
| `infrastructure` | Shared abstractions, reusable building blocks, and cross-cutting technical foundations, including `MessagePublisher` and the transactional outbox's `OutboxRepository` |

```mermaid
flowchart TB
    UI[Web UI]
    RABBIT_IN[RabbitMQ]

    subgraph Inbound["Inbound Adapters"]
        REST[REST]
        CONSUMER[Message Consumer]
    end

    subgraph Core["Application Core"]
        EVENTS[Spring Event Bus]
        HANDLER[Event Handlers]
        UC[Use Cases]
        APP[Application Services]
        DOM[Domain Model]
        PORTS[Outbound Ports]
        RECOVERY[Stalled Job Recovery Scheduler]

        EVENTS --> HANDLER
        HANDLER --> UC
        UC --> APP
        APP --> DOM
        APP --> PORTS
        RECOVERY --> UC
    end

    subgraph Shared["Shared Infrastructure"]
        PUBLISHER_API[MessagePublisher]
        OUTBOX_API[OutboxRepository]
        OCR_API[OcrEngine]
    end

    subgraph Outbound["Outbound Adapters"]
        AI[Spring AI]
        RETRIEVAL[Vector / Hybrid Retrieval]
        NLP[NLP Chunking]
        PDF[PDF Extraction]
        IMAGE[Image Extraction and Preprocessing]
        TESS[Tesseract OCR Engine]
        FILE[File Storage]
        MSG[RabbitMQ Message Publisher]
        RELAY[Outbox Relay and Cleanup]
        DB[JPA Persistence incl. Outbox]
        CLASSIFICATION[Rule-Based Query Classifier]
        DOC_CLASSIFIER[AI Document Classifier]
        WS[WebSocket]
    end

    UI --> REST
    REST --> UC

    RABBIT_IN --> CONSUMER
    CONSUMER --> EVENTS
    CONSUMER -.->|rejected after retries or unconvertible| DLQ[Dead-Letter Queue]

    APP --> PUBLISHER_API
    PUBLISHER_API --- MSG
    MSG -->|ingestion events| OUTBOX_API
    RELAY --> OUTBOX_API
    OUTBOX_API --- DB

    PORTS --- AI
    PORTS --- RETRIEVAL
    PORTS --- NLP
    PORTS --- PDF
    PORTS --- IMAGE
    PORTS --- FILE
    PORTS --- DB
    PORTS --- CLASSIFICATION
    PORTS --- DOC_CLASSIFIER
    PORTS --- WS

    AI --> OLLAMA[Ollama]
    AI --> OPENAI[OpenAI API]
    DOC_CLASSIFIER -->|chat model| OLLAMA
    DOC_CLASSIFIER -->|chat model| OPENAI
    RETRIEVAL --> VECTOR[pgvector]
    RETRIEVAL --> BM25[ParadeDB / BM25]
    VECTOR --> PG[(PostgreSQL)]
    BM25 --> PG
    NLP --> ICU[ICU4J / JTokkit]
    PDF --> PDFBOX[Apache PDFBox]
    PDF -->|page OCR fallback| OCR_API
    IMAGE -->|preprocessed image| OCR_API
    OCR_API --- TESS
    TESS --> OCR[Tesseract OCR]
    FILE --> FS[(File System)]
    MSG -.->|KB and chat events, direct| RABBIT_OUT[RabbitMQ]
    RELAY -->|publisher confirms| RABBIT_OUT
    DB --> PG
    WS --> UI_OUT[Web UI]

    classDef inbound fill:#1e3a5f,stroke:#60a5fa,color:#ffffff
    classDef core fill:#3b2d63,stroke:#a78bfa,color:#ffffff
    classDef shared fill:#5b3a1e,stroke:#f59e0b,color:#ffffff
    classDef outbound fill:#164e3e,stroke:#34d399,color:#ffffff
    classDef external fill:#334155,stroke:#94a3b8,color:#ffffff

    class REST,CONSUMER inbound
    class EVENTS,HANDLER,UC,APP,DOM,PORTS,RECOVERY core
    class PUBLISHER_API,OUTBOX_API,OCR_API shared
    class AI,RETRIEVAL,NLP,PDF,IMAGE,TESS,FILE,MSG,RELAY,DB,CLASSIFICATION,DOC_CLASSIFIER,WS outbound
    class UI,UI_OUT,RABBIT_IN,RABBIT_OUT,DLQ,OLLAMA,OPENAI,VECTOR,BM25,ICU,PDFBOX,OCR,FS,PG external

    style Inbound fill:#172638,stroke:#60a5fa,color:#ffffff
    style Core fill:#251d38,stroke:#a78bfa,color:#ffffff
    style Shared fill:#2e2112,stroke:#f59e0b,color:#ffffff
    style Outbound fill:#142e26,stroke:#34d399,color:#ffffff
```

---

## 🛠️ Technology Stack

| Technology | Purpose |
|---|---|
| Java | Backend development |
| Spring Boot | Application framework |
| Spring AI | AI model and vector store integration |
| Spring Data JPA | Relational persistence, including the transactional outbox |
| PostgreSQL | Database and transactional outbox (`SKIP LOCKED` polling) |
| pgvector | Vector storage and similarity search |
| ParadeDB | BM25 lexical search |
| RabbitMQ | Asynchronous messaging with publisher confirms |
| Ollama | Local AI model inference and embeddings |
| OpenAI API | Optional cloud inference and embeddings |
| Apache PDFBox | PDF text extraction |
| Tesseract OCR | Optical character recognition |
| ICU4J | Language-aware text segmentation |
| JTokkit | Token estimation |
| Docker Compose | Containerized deployment |

---

## 🤖 AI Models

HexaDocs supports interchangeable AI providers through Spring AI. Answer generation, query rewriting, document classification and receipt extraction share the configured chat provider, while embedding generation can use an independent provider.

| Provider | Answer generation | Query rewriting | Document classification | Receipt extraction | Embeddings |
|---|---|---|---|---|---|
| Ollama | Supported | Supported | Supported | Supported | Supported |
| OpenAI | Supported | Supported | Supported | Supported | Supported |

Document classification and receipt extraction use the chat model unless `DOCUMENT_CLASSIFIER_MODEL` or `RECEIPT_EXTRACTOR_MODEL` names another one (see [Document Classification](#document-classification) and [Receipt Extraction](#receipt-extraction)).

### Local configuration (recommended)

For a fully local deployment, configure `.env` as follows:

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

Using the same chat model for both tasks reduces model eviction and reloading on GPUs with limited VRAM. Separate models remain configurable; for example, `mistral` can be used for query rewriting when sufficient memory is available.

Required local models are downloaded automatically by the Ollama initialization service during Docker Compose startup. Models used exclusively through OpenAI do not require local downloads.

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

This configuration preserves local document indexing while using OpenAI for answer generation and query rewriting. Existing vectors can be reused if the embedding model and preprocessing remain unchanged.

### OpenAI chat and embeddings

To use OpenAI for embeddings as well, replace the embedding settings above with:

```dotenv
EMBEDDING_PROVIDER=openai
EMBEDDING_MODEL=text-embedding-3-small
EMBEDDING_DIMENSIONS=1536
EMBEDDING_DOCUMENT_PREFIX=""
EMBEDDING_QUERY_PREFIX=""
```

> **Embedding compatibility:** Changing the embedding model requires re-embedding existing documents, even if the dimensions match. Changing dimensions also requires a compatible pgvector schema migration or recreation. Updating environment variables alone does not migrate existing vectors. Preserve existing data before making schema changes.

OpenAI requires internet access, an [API key](https://platform.openai.com/api-keys), and available API billing or credits. API usage is billed separately from ChatGPT subscriptions. Keep API keys in the local `.env` file and never commit them to source control.

> **Privacy:** Cloud chat requests may include retrieved document excerpts, questions and conversation history. Cloud embedding requests transmit document chunks and search queries. Use Ollama for both providers when AI processing must remain local.

---

## 🔄 Processing Workflow

### Document Ingestion

```text
Document Upload                  ── detects the media type from the content (rejects unsupported files with 415),
                                 commits document + DocumentRegistered (outbox)
    ⇣
Ingestion Job Start           ── commits job + IngestionJobStarted (outbox)
    ⇣
Text Extraction
    ↓
OCR Fallback (if required)
    ↓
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
    └── Lexical Index (BM25, when enabled)
    ⇣
Job COMPLETED

⇣  event relayed from the outbox to RabbitMQ (publisher confirms) and consumed by the next stage
```

Every document type has exactly one processing strategy, checked at startup. A receipt's job completes only after its structured data is stored. If receipt extraction fails (for example the model output is not valid receipt JSON, or neither line items nor a total are printed), `ReceiptExtractionFailed` fails the job with that error. If the strategy cannot be selected or run (for example, the document no longer exists), `DocumentProcessingFailed` fails the job. A failing stage commits a `…Failed` event instead, and the job ends as `FAILED`, including document classification when the chat model cannot be reached. A job that stops making progress, for example because its next event was dead-lettered, is re-driven by stall recovery and fails with `Ingestion stalled at stage <stage> after <n> recovery attempts` if it still makes no progress. See [Event Delivery](#-event-delivery) for the outbox, its transaction boundaries, delivery guarantees, dead-lettering and recovery.

### Question Answering

```text
User Question
    ↓
Conversation Context
    ↓
Query Classification / Rewriting
    ↓
    ├── Specific Question
    │       ↓
    │   Retrieval Strategy
    │       ├── Vector-Only Search
    │       │       ↓
    │       │   Vector Similarity Search
    │       │
    │       └── Hybrid Search
    │               ├── Vector Similarity Search
    │               ├── BM25 Lexical Search
    │               └── Reciprocal Rank Fusion (RRF)
    │       ↓
    │   Context Construction
    │
    └── Document-Wide Question
            ↓
        Document Content Retrieval
            ↓
        Context Window Processing
    ↓
LLM Answer Generation
    ↓
Conversation Memory
```

Hybrid retrieval combines semantic similarity with lexical relevance. Vector search captures conceptual relationships, while BM25 improves retrieval of specific terms, identifiers, error codes, and technical terminology. Reciprocal Rank Fusion combines both ranked result sets into a unified ranking.

---

## 📦 Prerequisites

For containerized deployment:

- Docker Engine or Docker Desktop
- Docker Compose v2
- Sufficient RAM and disk space for local AI models
- A compatible GPU and drivers for optional hardware acceleration

GPU acceleration is recommended for larger local language models but is not required. OpenAI inference does not require a local GPU.

Hardware requirements depend on the selected models, context length, and available system resources.

---

## 🐳 Running the System

HexaDocs provides multiple Docker Compose configurations for different hardware environments.

The base configuration starts the application and its required infrastructure:

- HexaDocs application
- PostgreSQL with pgvector and optional ParadeDB support
- RabbitMQ
- Ollama
- Ollama model initialization service

The base stack includes Ollama even when both AI providers are configured to use OpenAI; the model initialization service skips local downloads in that case.

### Docker Compose Configurations

| Configuration | Purpose |
|---|---|
| `docker-compose.yaml` | Base configuration with CPU inference |
| `docker-compose.nvidia.yaml` | NVIDIA GPU acceleration |
| `docker-compose.amd.yaml` | AMD GPU acceleration on native Linux |
| `docker-compose.amd-wsl.yaml` | AMD GPU acceleration under Windows with WSL2 |

GPU-specific Compose files extend the base configuration and should not be started independently.

### 🖥️ CPU

```bash
docker compose up -d
```

No GPU-specific configuration is required.

CPU inference may be significantly slower when using larger language models.

### 🟢 NVIDIA GPU

Requires a compatible NVIDIA GPU, drivers, and GPU-enabled Docker environment.

```bash
docker compose -f docker-compose.yaml -f docker-compose.nvidia.yaml up -d
```

### 🔴 AMD GPU — Native Linux

Uses the ROCm-enabled Ollama image and exposes the required Linux GPU devices to the container.

```bash
docker compose -f docker-compose.yaml -f docker-compose.amd.yaml up -d
```

A compatible AMD GPU and ROCm-capable host environment are required.

### 🔴 AMD GPU — Windows / WSL2

Uses the ROCm-enabled Ollama image with WSL2 GPU passthrough and automatic installation of the AMD ROCDXG runtime.

```bash
docker compose -f docker-compose.yaml -f docker-compose.amd-wsl.yaml up -d
```

Requirements:

- Windows with WSL2 enabled
- Docker Desktop using the WSL2 backend
- Compatible AMD GPU and graphics drivers
- Internet access during initial runtime installation

The ROCDXG runtime is installed automatically inside the Ollama container. No separate native Ollama installation or Ubuntu distribution is required.

The first startup may take longer because the runtime and required dependencies must be downloaded.

> **Compatibility note:** AMD GPU acceleration through Docker Desktop and WSL2 is an experimental configuration. Compatibility may vary depending on the GPU, graphics driver, WSL version, and Ollama image.

Successfully tested with:

- Windows 11
- Docker Desktop with WSL2
- AMD Radeon RX 9070 XT (16 GB)
- ROCm 7.2
- `gfx1201` architecture

### 🔍 Verifying GPU Acceleration

After startup, inspect the Ollama logs:

```bash
docker logs ollama
```

Run a model or submit a question through HexaDocs, then check the active models:

```bash
docker exec ollama ollama ps
```

The `PROCESSOR` column indicates whether the model is running on the CPU, GPU, or a combination of both.

For continuous monitoring in PowerShell:

```powershell
while ($true) {
    Clear-Host
    docker exec ollama ollama ps
    Start-Sleep -Seconds 1
}
```

### Model Memory and Performance

GPU acceleration does not guarantee that multiple models can remain resident in VRAM. On the tested RX 9070 XT, Qwen 2.5 14B used approximately 9.7 GiB, Mistral 7B used 5.2 GiB, and Nomic used 0.31 GiB. With an 8192-token chat context, switching between the two chat models caused repeated evictions and expensive reloads.

Using a single chat model for generation and rewriting is recommended on this hardware. Actual memory usage depends on quantization, context length, runtime and other GPU allocations. The `100% GPU` indicator describes model placement, not inference throughput or model-loading latency.

### 🛑 Stopping the System

```bash
docker compose down
```

When using a GPU-specific configuration, use the same Compose files that were used to start the system.

---

## 💾 Persistent Storage

HexaDocs uses Docker named volumes to preserve application data between container restarts and recreations.

| Volume | Purpose |
|---|---|
| Database volume | Database records, document vectors, search indexes, and pending outbox events |
| `ollama_data` | Downloaded AI models |
| `documents_data` | Uploaded documents |

> Running `docker compose down -v` removes the associated named volumes and may permanently delete stored documents, database records, and downloaded models.

### Upload progress

Uploading returns `202` immediately, and the pipeline then runs asynchronously. The page polls `GET /api/documents/{documentId}/ingestion` and shows each uploaded document moving through `QUEUED`, `EXTRACTING`, `CLASSIFYING`, `INDEXING` and `COMPLETED` (or `FAILED` with the error), so you can see when it is ready to ask about.

### Supported media types

The media type of an upload is detected from its content (file signature) and recorded on the document (`HEX_DOCUMENTS.MEDIA_TYPE`). The client `Content-Type` and the file name are ignored. Content that is empty, undetectable or not in the supported set is rejected with HTTP 415 before any document, ingestion job or stored file is created. Files are stored with an extension that follows the recorded media type.

| Variable | Default | Description |
|---|---|---|
| `DOCUMENT_SUPPORTED_MEDIA_TYPES` | `application/pdf,image/jpeg,image/png` | Comma-separated media types accepted on upload. GIF, TIFF, WebP and other types are rejected with HTTP 415 |

### Upload cleanup and orphan sweep

If an upload fails and its transaction rolls back, the stored file is deleted immediately. A crash or an uncertain transaction outcome can still leave a file without a document, so a periodic sweep removes stored entries that have no `HEX_DOCUMENTS` row. Entries younger than the grace period are never removed, so the grace period must be longer than the longest upload transaction. The sweep only looks at UUID-named directories directly under the storage root and does not follow symbolic links.

| Variable | Default | Description |
|---|---|---|
| `DOCUMENT_STORAGE_SWEEP_ENABLED` | `true` | Enables the orphan sweep |
| `DOCUMENT_STORAGE_SWEEP_INTERVAL` | `PT1H` | Time between sweeps (ISO-8601 duration) |
| `DOCUMENT_STORAGE_SWEEP_GRACE_PERIOD` | `PT1H` | Minimum age before an orphan is removed |

### Schema changes before the first release

HexaDocs is not released yet, so the Liquibase changesets describe the current schema rather than its history. A change to an existing table is made in that table's original changeset. A database created by an older build then fails at startup with a Liquibase checksum validation error. Never bypass that check. Reconcile the database explicitly instead, or recreate it, which deletes all data.

For example, the stalled job recovery added `UPDATED_AT`, `RECOVERY_ATTEMPTS` and an index to `HEX_INGESTION_JOBS` in `003-create-ingestion-jobs.xml`. An existing database is reconciled without data loss in one transaction:

```sql
BEGIN;
ALTER TABLE HEX_INGESTION_JOBS ADD COLUMN UPDATED_AT TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP;
ALTER TABLE HEX_INGESTION_JOBS ALTER COLUMN UPDATED_AT DROP DEFAULT;
ALTER TABLE HEX_INGESTION_JOBS ADD COLUMN RECOVERY_ATTEMPTS INTEGER NOT NULL DEFAULT 0;
ALTER TABLE HEX_INGESTION_JOBS ALTER COLUMN RECOVERY_ATTEMPTS DROP DEFAULT;
CREATE INDEX IDX_JOB_STATUS_UPDATED_AT ON HEX_INGESTION_JOBS (STATUS, UPDATED_AT);
-- Liquibase recalculates and stores the checksum of exactly this changeset on the next start.
UPDATE DATABASECHANGELOG SET MD5SUM = NULL
WHERE ID = '003-create-ingestion-jobs' AND AUTHOR = 'hirannor'
  AND FILENAME = 'adapter/persistence/ddl/1.0.0/003-create-ingestion-jobs.xml';
COMMIT;
```

Document classification added `DOCUMENT_TYPE` to `HEX_DOCUMENTS` (`001-create-documents.xml`) and `DOCUMENT_CLASSIFIED` to `HEX_INGESTION_JOBS` (`003-create-ingestion-jobs.xml`). Both columns are set by the domain and have no database default. The temporary defaults below only fill existing rows: existing documents become `GENERAL`, and existing jobs keep their status.

```sql
BEGIN;
ALTER TABLE HEX_DOCUMENTS ADD COLUMN DOCUMENT_TYPE VARCHAR(32) NOT NULL DEFAULT 'GENERAL';
ALTER TABLE HEX_DOCUMENTS ALTER COLUMN DOCUMENT_TYPE DROP DEFAULT;
ALTER TABLE HEX_INGESTION_JOBS ADD COLUMN DOCUMENT_CLASSIFIED BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE HEX_INGESTION_JOBS ALTER COLUMN DOCUMENT_CLASSIFIED DROP DEFAULT;
UPDATE DATABASECHANGELOG SET MD5SUM = NULL
WHERE AUTHOR = 'hirannor'
  AND ((ID = '001-create-documents' AND FILENAME = 'adapter/persistence/ddl/1.0.0/001-create-documents.xml')
    OR (ID = '003-create-ingestion-jobs' AND FILENAME = 'adapter/persistence/ddl/1.0.0/003-create-ingestion-jobs.xml'));
COMMIT;
```

An unfinished job whose text was already extracted is then re-driven through classification by stall recovery.

Structured receipt extraction added `STRUCTURED_DATA_STORED` to `HEX_INGESTION_JOBS` (`003-create-ingestion-jobs.xml`) and new tables (`011-create-receipts.xml`, created by Liquibase on the next start). Existing jobs have no stored structured data:

```sql
BEGIN;
ALTER TABLE HEX_INGESTION_JOBS ADD COLUMN STRUCTURED_DATA_STORED BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE HEX_INGESTION_JOBS ALTER COLUMN STRUCTURED_DATA_STORED DROP DEFAULT;
UPDATE DATABASECHANGELOG SET MD5SUM = NULL
WHERE ID = '003-create-ingestion-jobs' AND AUTHOR = 'hirannor'
  AND FILENAME = 'adapter/persistence/ddl/1.0.0/003-create-ingestion-jobs.xml';
COMMIT;
```

The same release moved the document pipeline's events into stage packages, which changes their type names in messages. Let running ingestion jobs finish before upgrading: messages still queued or in the outbox under the old names are dead-lettered, and their jobs wait for stall recovery to re-drive them.

Once HexaDocs is released, applied changesets become immutable and schema changes are added as new changesets.

---

## 📨 Event Delivery

Ingestion events go through a PostgreSQL transactional outbox. No extra infrastructure is involved.

```mermaid
flowchart LR
    SERVICE[Application Service]
    HANDLERS[Ingestion Event Handlers]

    subgraph TX["One database transaction"]
        CHANGE[Business change]
        ROW[Outbox row]
    end

    subgraph Messaging["RabbitMQ Messaging Adapter"]
        PUBLISHER[RabbitMqMessagePublisher]
        RELAY[Scheduled Outbox Relay]
        CLEANUP[Outbox Cleanup]
        CONSUMER[Message Consumer]
        RECOVERER[Dead-Lettering Recoverer]
    end

    REPO[OutboxRepository]
    JPA[JPA Outbox Repository]
    RABBIT[RabbitMQ]
    DLQ[messages.dlx → messages.dlq]
    RECOVERY[Stalled Job Recovery]

    SERVICE --> CHANGE
    SERVICE -->|MessagePublisher| PUBLISHER
    PUBLISHER -->|ingestion events| REPO
    PUBLISHER -.->|KB and chat events, direct| RABBIT
    REPO --- JPA
    JPA --> ROW
    RELAY -->|claim due rows, SKIP LOCKED| REPO
    RELAY -->|publish, await confirm| RABBIT
    CLEANUP -->|delete published rows after retention| REPO
    RABBIT --> CONSUMER
    CONSUMER --> HANDLERS
    HANDLERS --> SERVICE
    CONSUMER -->|retries exhausted or unconvertible| RECOVERER
    RECOVERER -->|reject, no requeue| DLQ
    RECOVERY -->|stalled jobs: re-drive stage event or fail| SERVICE

    classDef core fill:#3b2d63,stroke:#a78bfa,color:#ffffff
    classDef outbound fill:#164e3e,stroke:#34d399,color:#ffffff
    classDef shared fill:#5b3a1e,stroke:#f59e0b,color:#ffffff
    classDef external fill:#334155,stroke:#94a3b8,color:#ffffff

    class SERVICE,HANDLERS,RECOVERY core
    class PUBLISHER,RELAY,CLEANUP,CONSUMER,RECOVERER,JPA outbound
    class REPO shared
    class CHANGE,ROW,RABBIT,DLQ external

    style TX fill:#1e293b,stroke:#94a3b8,color:#ffffff,stroke-dasharray: 5 5
    style Messaging fill:#142e26,stroke:#34d399,color:#ffffff
```

- **Components.**
  - `RabbitMqMessagePublisher` (the `MessagePublisher`), `OutboxRelay` and `OutboxCleanup` are in the RabbitMQ messaging adapter.
  - They depend only on the shared `OutboxRepository` interface in `infrastructure/messaging/outbox`.
  - The JPA persistence adapter implements it on `HEX_OUTBOX_MESSAGES`. It uses native PostgreSQL SQL for `INSERT … ON CONFLICT DO NOTHING` and `FOR UPDATE SKIP LOCKED`, dirty checking for status updates, and JPQL for the cleanup.
- **Write.** Publishing an ingestion event appends a row in the caller's database transaction, so the business change and its event commit or roll back together. Called without a transaction, the row is written in a short transaction of its own. Appending the same `MessageId` again with identical content is skipped without failing the caller's transaction. Different content under the same id is rejected as a bug.
- **Relay.** A scheduled poller claims due rows in insertion order with `SELECT … FOR UPDATE SKIP LOCKED` and sends them one at a time to the existing exchange (routing key `messages`). It uses publisher confirms and mandatory returns.
  - A row is marked published only after a positive broker ack.
  - A nack, confirm timeout, unroutable return or connection failure keeps the row pending, records `ATTEMPTS` and `LAST_ERROR`, and schedules a retry with exponential backoff. Rows are never dropped.
- **Duration.** A relay batch holds its row locks and one database connection until every message in it has been sent and confirmed. That is up to about batch size × confirm timeout when the broker acknowledges slowly. A batch ends at its first failure.
- **Cleanup.** Published rows older than the retention are deleted. Pending rows are never deleted.
- **Uploads** no longer depend on RabbitMQ. With the broker down, an upload still returns `202 Accepted` and its event waits in the outbox until the broker is back, including across application restarts.

### Routing

| Messages | Delivery |
|---|---|
| `DocumentRegistered`, `IngestionJobStarted`, `DocumentTextExtracted`, `DocumentTextExtractionFailed`, `DocumentClassified`, `DocumentClassificationFailed`, `DocumentProcessingFailed`, `DocumentVectorIndexed`, `DocumentVectorIndexingFailed` | Transactional outbox |
| `KnowledgeBaseCreated`, `AnswerGenerated` | Sent directly to RabbitMQ, as before |

A new ingestion event type must be added to `RabbitMqMessagePublisher.OUTBOX_ROUTED`, as well as to the trusted packages in `RabbitMqMessagingConfiguration.messageConverter()`.

### Delivery semantics and ordering

- **At-least-once.** If the relay crashes, or its transaction fails after the broker ack but before the row is marked published, the message is sent again. The idempotent ingestion consumers absorb such duplicates. The AMQP `message-id` equals the event's `MessageId`, which is also the row's `MESSAGE_ID`.
- **Ordering.** Rows are polled in insertion order, but there is no strict global order:
  - a row that is backing off is overtaken by later rows
  - several application instances relay concurrently
  - transactions can commit out of sequence order

  The pipeline needs only per-job causal order. That holds because each stage event is produced only by consuming the previous one.

### Transaction boundaries

| Step | Transaction |
|---|---|
| Upload | One transaction: `HEX_DOCUMENTS` row, stored file (deleted on rollback) and `DocumentRegistered` |
| Job start | One transaction: `HEX_INGESTION_JOBS` row and `IngestionJobStarted` |
| Text extraction | Loading the file, PDF parsing and OCR run outside any transaction. Then one short transaction writes the page texts (`HEX_DOCUMENT_TEXTS`), the job's text-extraction progress and `DocumentTextExtracted`. If it fails, all three roll back, and `DocumentTextExtractionFailed` is written afterwards in its own transaction. |
| Document classification | Loading the page texts and the chat model call run outside any transaction. Then one short transaction locks the job row and rechecks it: if the job is finished or already classified, the result is late or a duplicate and is discarded without changes or events. Otherwise it writes the document type, the job's classification progress and `DocumentClassified`. If it fails, all three roll back, and `DocumentClassificationFailed` is written afterwards in its own transaction. |
| Processing by document type | Reading the document and selecting the strategy write nothing, so they need no transaction. The strategy runs in the same consumer call. If selection fails, `DocumentProcessingFailed` is written in its own short transaction. The receipt strategy only writes `ReceiptProcessingRequested`, in its own short transaction. |
| Receipt extraction | The job is read first: a finished job is skipped, and a job whose receipt is already stored publishes `ReceiptExtracted` again without a model call. Otherwise loading the page texts and the chat model call run outside any transaction. Then one short transaction locks the job row and rechecks it: if the job is finished or its structured data is already stored, the result is discarded without changes or events. Otherwise it writes the receipt rows, the job's progress and `ReceiptExtracted`. If it fails, all of them roll back, and `ReceiptExtractionFailed` is written afterwards in its own transaction. |
| Vector indexing | Chunking, embedding and vector writes run outside any transaction. Re-indexing is idempotent (deterministic vector ids, obsolete chunks removed), so a crash before the event is stored simply re-runs indexing on redelivery. `DocumentVectorIndexed` / `DocumentVectorIndexingFailed` are written in their own short transaction. |
| Complete / fail | One transaction updating the job, loaded with a row lock |
| Stall recovery | One transaction per batch: claims stalled jobs with `FOR UPDATE SKIP LOCKED`, and for each job writes the recovery attempt (or the failure) together with the re-drive event |

### Dead-letter handling

`messages.queue` is declared with a dead-letter exchange. A message the application gives up on is rejected without requeueing, and the broker moves the **original message** to `messages.dlx` → `messages.dlq`. The broker keeps its properties and headers (AMQP `message-id` = `MessageId`, type header `__TypeId__`) and adds an `x-death` header with the reason and source queue.

| Failure | Handling |
|---|---|
| Processing failure (an exception escapes the event handler, e.g. the database is unreachable) | Retried by the listener: `messaging.rabbit.retry.max-attempts` attempts in all, 2 s → 10 s backoff. Then dead-lettered. |
| Poison message (body that is not valid JSON, type header missing or not in the trusted packages) | Not retried. Dead-lettered after the first attempt, never requeued in a loop. |

Pipeline-stage failures (OCR, embedding, …) are not processing failures in this sense: the stage turns them into `…Failed` events, and the job ends as `FAILED`.

Each dead-lettered message is logged at `ERROR`, with the cause:

```text
Message dead-lettered | messageId=… | type=… | ingestionJobId=… | reason=…
```

`ingestionJobId` is read from the message body when it has one.

#### Queue migration for existing RabbitMQ data

RabbitMQ cannot add dead-letter arguments to an existing queue. If `messages.queue` was created by an older HexaDocs version, the listener refuses to start: the queue declaration fails with `PRECONDITION_FAILED - inequivalent arg 'x-dead-letter-exchange'`, and the container stops because mismatched queues are fatal. It never consumes silently without dead-lettering. Recreate the queue once:

1. Stop the application.
2. Check that the queue holds no messages:
   ```bash
   docker compose exec rabbitmq rabbitmqctl list_queues name messages_ready messages_unacknowledged
   ```
   Both counts of `messages.queue` must be `0`. If not, don't purge or delete the queue: start the previous HexaDocs version until it has drained the queue, then repeat.
3. Delete the queue:
   ```bash
   docker compose exec rabbitmq rabbitmqctl delete_queue messages.queue
   ```
4. Start the application. It declares `messages.queue` with the dead-letter arguments, plus `messages.dlx` and `messages.dlq`.

Ingestion events that are still pending in the outbox are not affected: the relay keeps retrying them until the queue exists again.

#### Replaying dead-lettered messages (manual)

Fix the cause first, otherwise the replayed message is dead-lettered again.

1. Inspect the messages in the management UI (<http://localhost:15672> → Queues → `messages.dlq` → Get messages), or check the log line above.
2. Enable the shovel plugins once (`docker compose exec rabbitmq rabbitmq-plugins enable rabbitmq_shovel rabbitmq_shovel_management`).
3. In the management UI, open `messages.dlq` → **Move messages**, and enter `messages.queue` as the destination. The shovel moves the messages with their properties and headers.

Replay is safe because the ingestion consumers are idempotent: an event for a finished job, or for a stage that already succeeded, is skipped. A replay does not reset a job that stall recovery has already failed. There is no UI or REST endpoint for dead-lettered messages.

### Stalled job recovery

A job can stall when its next event is dead-lettered or lost. Every job state change records `UPDATED_AT`. A scheduled recovery treats a `PENDING` or `RUNNING` job as **stalled** when `UPDATED_AT` is older than `INGESTION_STALL_THRESHOLD`.

- **Re-drive.** The job's current stage is re-driven by publishing that stage's existing input event again through the outbox:

  | Current stage | Derived from | Re-driven with |
  |---|---|---|
  | `JOB_START` | `PENDING` | The job is started (`IngestionJobStarted`) |
  | `TEXT_EXTRACTION` | `RUNNING`, text not extracted | `IngestionJobStarted` |
  | `DOCUMENT_CLASSIFICATION` | `RUNNING`, text extracted, document not classified | `DocumentTextExtracted` |
  | `VECTOR_INDEXING` | `RUNNING`, document classified (for a receipt this includes its extraction) | `DocumentClassified` |

  The `RECOVERY_ATTEMPTS` increment, `UPDATED_AT` and the outbox row are written in one transaction. The attempt counts as activity, so the job is re-driven again only after another full threshold without progress.
- **Failure.** A job that is still stalled after `INGESTION_RECOVERY_MAX_ATTEMPTS` re-drives becomes `FAILED` with `Ingestion stalled at stage <stage> after <n> recovery attempts`. No new events are introduced.
- **Concurrency.** Recovery claims jobs with `FOR UPDATE SKIP LOCKED`. It is safe with several application instances and never handles the same job twice at once. Pipeline state changes (text extracted, document classified, complete, fail) load the job with a row lock too. Each side therefore decides on the latest committed state, and a late original event or a re-driven one can never overwrite `COMPLETED` or `FAILED`. Together with the idempotent consumers, only one of them takes effect.
- **Untouched jobs.** Jobs within the threshold, and `COMPLETED` or `FAILED` jobs, are never changed.
- **Bounds.** Recovery publishes at most `INGESTION_RECOVERY_MAX_ATTEMPTS` events per job over the job's lifetime, then fails the job. During a long broker outage, re-drive rows wait in the outbox like any other event. Rows may stay pending even after their job has been failed, and are delivered and skipped once the broker is back. The number of recovery rows is bounded per job, not by the number of active jobs.

> **Limitations.** Stall detection only sees whether the job's state changed. It cannot tell a lost event from a slow but healthy stage:
> - A stage that takes longer than the threshold, including the time its event waits in the queue behind other documents, is re-driven while it is still running. Idempotency keeps the result correct, but the expensive work (OCR, the classification model call, embedding) can run again.
> - A healthy job that exceeds the threshold `INGESTION_RECOVERY_MAX_ATTEMPTS + 1` times in a row is failed prematurely, for example during a broker outage that lasts longer than about `(INGESTION_RECOVERY_MAX_ATTEMPTS + 1) × INGESTION_STALL_THRESHOLD`.
>
> Keep the threshold well above the longest normal stage duration, including queue wait, for your documents and hardware.

| Variable | Default | Description |
|---|---|---|
| `RABBITMQ_DEAD_LETTER_EXCHANGE` | `messages.dlx` | Dead-letter exchange of `messages.queue` |
| `RABBITMQ_DEAD_LETTER_QUEUE` | `messages.dlq` | Queue that keeps dead-lettered messages |
| `INGESTION_STALL_THRESHOLD` | `PT30M` | Time without a job state change after which an unfinished job is stalled |
| `INGESTION_RECOVERY_SCAN_INTERVAL` | `PT1M` | Delay between recovery runs |
| `INGESTION_RECOVERY_MAX_ATTEMPTS` | `3` | Re-drives per job before a stalled job is failed (at least 1) |

### Outbox settings

| Variable | Default | Description |
|---|---|---|
| `OUTBOX_POLL_INTERVAL` | `PT1S` | Delay between relay runs |
| `OUTBOX_BATCH_SIZE` | `50` | Maximum rows claimed per run |
| `OUTBOX_CONFIRM_TIMEOUT` | `PT5S` | Maximum wait for a publisher confirm |
| `OUTBOX_BACKOFF_INITIAL_DELAY` | `PT2S` | Delay after the first failed attempt |
| `OUTBOX_BACKOFF_MULTIPLIER` | `2.0` | Growth factor per further attempt |
| `OUTBOX_BACKOFF_MAX_DELAY` | `PT5M` | Upper bound of the retry delay |
| `OUTBOX_CLEANUP_INTERVAL` | `PT1H` | Delay between cleanup runs |
| `OUTBOX_RETENTION` | `P7D` | Age after which published rows are deleted |

---

## 🧪 OCR — Tesseract Setup

HexaDocs uses Tesseract OCR as a fallback mechanism for PDF pages when embedded text layers are missing or corrupted, and as the only text source for JPEG and PNG images (`adapter.image-extraction: ocr-image-text-extractor`, one page per image, extraction method `OCR`; transparency is flattened onto white before recognition).

OCR is one shared component: the `OcrEngine` interface (`infrastructure/ocr`) is implemented by the Tesseract adapter (`adapter.ocr: tesseract`), which owns the Tesseract configuration and serializes calls to its single instance. Text extractors use the interface rather than configuring Tesseract themselves. The extraction stage selects the extractor by the document's recorded media type. A media type with no registered extractor fails the stage, and the job ends `FAILED` with `No text extractor registered for media type: …`. The registered extractors and their media types are logged at startup (`Text extractor registered | …`).

### Image preprocessing

Before OCR, a JPEG or PNG image is prepared by the image extraction adapter. PDF pages are not preprocessed, so PDF extraction is unchanged. The steps run in this order, and each can be switched off:

1. **Orientation:** the JPEG EXIF orientation is applied, so a photo taken sideways is recognized upright. Java's image decoder ignores it otherwise.
2. **Grayscale.**
3. **Background normalization:** the paper brightness is estimated per block and divided out, which flattens shadows, gradients and tinted paper. Thresholding is left to Tesseract.
4. **Upscaling:** the median height of the text components is estimated, and small text is upscaled (bicubic) to the target height, bounded by a maximum factor and a maximum pixel count.
5. **Deskewing:** the skew of the text lines is detected with a projection profile and corrected when it is at least 0.3°.

The steps and defaults were chosen by measuring OCR quality on synthetic degraded images. Contrast stretching, adaptive (Sauvola) binarization, sharpening and other page segmentation modes were measured too and rejected. The method, the results and the opt-in evaluation test are described in [OCR Preprocessing](docs/OCR-PREPROCESSING.md). Preprocessing a 12-megapixel photo takes about a second; the time and the effective resolution are logged at `DEBUG` (`Image preprocessed | …`).

| Variable | Default | Description |
|---|---|---|
| `IMAGE_PREPROCESSING_ENABLED` | `true` | Runs the preprocessing at all. `false` recognizes the decoded image as is |
| `IMAGE_PREPROCESSING_ORIENTATION` | `true` | Applies the JPEG EXIF orientation |
| `IMAGE_PREPROCESSING_BACKGROUND_NORMALIZATION` | `true` | Flattens shadows and uneven lighting |
| `IMAGE_PREPROCESSING_TARGET_TEXT_HEIGHT` | `24` | Median text height in pixels that small text is upscaled to. `0` disables upscaling |
| `IMAGE_PREPROCESSING_MAX_SCALE` | `4.0` | Largest upscaling factor |
| `IMAGE_PREPROCESSING_MAX_PIXELS` | `30000000` | Largest pixel count of an upscaled image |
| `IMAGE_PREPROCESSING_DESKEW_MAX_ANGLE` | `15` | Largest skew in degrees that is detected and corrected (at most 45). `0` disables deskewing |

Tesseract's own settings (language, page segmentation mode 1 with orientation detection, LSTM engine) are shared with the PDF OCR fallback and unchanged; page segmentation mode 1 already turns images rotated by 90° or 180° upright.

### Native Installation

When running the application directly on the host machine, Tesseract must be installed locally.

**Windows**

Download the installer from:

https://github.com/UB-Mannheim/tesseract/wiki

**Linux**

```bash
sudo apt install tesseract-ocr
```

**macOS**

```bash
brew install tesseract
```

For containerized deployments, Tesseract and the required language data must be available inside the application container rather than on the host machine.

**Native library versions.** On Windows, Tess4J uses its bundled Tesseract and Leptonica DLLs. On Linux and macOS it loads the system libraries, and Tess4J 5.22 needs Tesseract 5.5 and a recent Leptonica: with an older Leptonica (for example 1.82 on Ubuntu 24.04), every OCR call fails with `UnsatisfiedLinkError` (`pixFindBaselinesGen`). The Docker runtime image is therefore based on Ubuntu 26.04 (Tesseract 5.5.0, Leptonica 1.86.0).

### 🌍 Language Support

Tesseract requires trained language data for the languages being processed.

For example, Hungarian language support can be obtained from:

https://github.com/tesseract-ocr/tessdata_best/blob/main/hun.traineddata

On Ubuntu, the corresponding language package can also be installed using:

```bash
sudo apt install tesseract-ocr-hun
```

### ⚙️ Environment Configuration

Configure the `TESSDATA_PREFIX` environment variable to point to the directory containing the `.traineddata` files.

Windows PowerShell example:

```powershell
$env:TESSDATA_PREFIX = "C:\Program Files\Tesseract-OCR\tessdata"
```

The installed language data must match the OCR languages configured in the application.

---

## 🧪 RAG Evaluation

HexaDocs includes a synthetic technical manual and a
reproducible evaluation suite for testing retrieval quality,
conversational reasoning, document-wide analysis,
hallucination prevention, and inference performance.

- [RAG Evaluation Guide](docs/RAG-EVALUATION.md)
- [Sample Test Document](samples/hexadocs_rag_test.pdf)

---

## 💬 Typical Workflow

1. Open http://localhost:8080
2. Create a Knowledge Base.
3. Upload one or more PDF, JPEG or PNG documents.
4. Wait for the ingestion pipeline to complete.
5. Create a conversation.
6. Ask questions about your documents.

Example questions:

- What are the main topics covered in this document?
- What are the specified operating requirements?
- Summarize the entire document.
- What are the differences between the described approaches?
- Can you explain that in more detail?

---

## ⚙️ Configuration

HexaDocs provides application-level configuration for:

- Independent chat and embedding provider selection
- Answer generation, query rewriting, document classification and embedding model selection
- Embedding dimensions and model-specific document/query prefixes
- OpenAI API credentials
- LLM temperature and output token limits
- Vector-only or hybrid retrieval strategy
- Retrieval result limits
- Vector similarity thresholds
- Hybrid retrieval candidate limits
- Reciprocal Rank Fusion (RRF) rank constant
- Document storage
- Document extraction
- Text chunking
- OCR languages and extraction parameters
- Messaging and persistence adapters
- Transactional outbox relay, retry backoff and retention

Infrastructure configuration is managed through Docker Compose, environment variables in `.env`, and application configuration properties. Copy `.env.example` to `.env` if available, configure credentials and model settings, and restart the application after changes. When running directly from an IDE, supply the environment variables to the run configuration.

### Retrieval Configuration

```dotenv
RETRIEVAL_HYBRID_ENABLED=true
RETRIEVAL_TOP_K=5
RETRIEVAL_SIMILARITY_THRESHOLD=0.50
RETRIEVAL_CANDIDATE_TOP_K=25
RETRIEVAL_RRF_RANK_CONSTANT=60
```

Hybrid retrieval requires a PostgreSQL instance with ParadeDB's `pg_search` extension and a BM25 index. Setting `RETRIEVAL_HYBRID_ENABLED=false` enables vector-only retrieval.

### Document Classification

Each ingested document is classified once, after text extraction, with one call to the chat provider. The model receives the leading part of the extracted text and must answer with exactly `RECEIPT` or `GENERAL`. Surrounding quotes, markdown and punctuation are tolerated. Any other answer (an explanation, an unknown type, an empty response) is treated as uncertain, logged at `WARN` and recorded as `GENERAL`. If the model cannot be reached or returns an error, the job ends `FAILED` with that error. The type can be checked with read-only SQL:

```sql
SELECT NAME, MEDIA_TYPE, DOCUMENT_TYPE FROM HEX_DOCUMENTS ORDER BY CREATED_AT DESC;
```

| Variable | Default | Description |
|---|---|---|
| `DOCUMENT_CLASSIFIER_MODEL` | `CHAT_MODEL` | Chat model used for classification. Docker Compose pulls it through Ollama when it differs from the other chat models |
| `DOCUMENT_CLASSIFIER_TEMPERATURE` | `0.0` | Sampling temperature |
| `DOCUMENT_CLASSIFIER_MAX_TOKENS` | `8` | Output token limit; the answer is a single word |
| `DOCUMENT_CLASSIFIER_MAX_INPUT_CHARACTERS` | `4000` | Leading characters of the extracted text sent to the model |

### Receipt Extraction

A document classified as `RECEIPT` gets one more call to the chat provider. The model receives the receipt's extracted text and a JSON schema, and must copy the printed values: merchant name, purchase date and time, currency (ISO 4217), line items (description, quantity, unit price, discount, line total), adjustments such as discounts or deposits, taxes, and the total. A value that is not printed is left empty; the model must not calculate. The output is parsed strictly: invalid JSON, an invalid date, time or currency code, a line item without a description, or a receipt with neither line items nor a total fails the job with that error. A receipt longer than `RECEIPT_EXTRACTOR_MAX_INPUT_CHARACTERS` fails rather than being cut. The values can be checked with read-only SQL:

```sql
SELECT r.MERCHANT_NAME, r.PURCHASE_DATE, r.CURRENCY_CODE, r.TOTAL_AMOUNT,
       i.LINE_NUMBER, i.DESCRIPTION, i.QUANTITY, i.UNIT_PRICE, i.DISCOUNT_AMOUNT, i.LINE_TOTAL
FROM HEX_RECEIPTS r LEFT JOIN HEX_RECEIPT_LINE_ITEMS i ON i.RECEIPT_ID = r.RECEIPT_ID
ORDER BY r.CREATED_AT DESC, i.LINE_NUMBER;
```

| Variable | Default | Description |
|---|---|---|
| `RECEIPT_EXTRACTOR_MODEL` | `CHAT_MODEL` | Chat model used for extraction. Docker Compose pulls it through Ollama when it differs from the other chat models |
| `RECEIPT_EXTRACTOR_TEMPERATURE` | `0.0` | Sampling temperature |
| `RECEIPT_EXTRACTOR_MAX_TOKENS` | `2048` | Output token limit for the JSON answer |
| `RECEIPT_EXTRACTOR_MAX_INPUT_CHARACTERS` | `8000` | Longest receipt text sent to the model; longer receipts fail |
| `RECEIPT_INDEXING_ENABLED` | `true` | Also index receipts for chat. When `false`, a receipt's job completes once its structured data is stored |

---

## ⚠️ Limitations

- Document ingestion supports PDF, JPEG and PNG. Images are OCR-ed as one page after preprocessing. Blurred photos, skew beyond the deskew limit, perspective distortion, light text on a dark background and complex layouts (for example right-aligned price columns that Tesseract reads as a separate block) are still recognized poorly. An image with no recognizable text fails with `No text could be recognized in the image`. Images larger than 50 million pixels, CMYK JPEGs and other files the Java image decoder cannot read fail with `Image could not be read`. Multi-image documents and other image formats (TIFF, HEIC, WebP) are not supported.
- Document classification knows only `GENERAL` and `RECEIPT`, sees only the leading `DOCUMENT_CLASSIFIER_MAX_INPUT_CHARACTERS` of the text, and can misclassify. The type selects the processing strategy, and it is not shown in the UI or editable. Every ingestion needs the chat model: when it is unreachable, the job fails.
- Receipt extraction copies what the OCR text and the model give; OCR errors and model mistakes end up in the stored values. Values are not validated or cross-checked against the total, products are not normalized or categorized, duplicate receipts are not detected, and the stored data cannot be reviewed or corrected yet. Extraction counts towards the stall threshold, and the upload progress shows `Indexing…` while it runs. With `RECEIPT_INDEXING_ENABLED=false` a receipt is not searchable in chat.
- OCR accuracy depends on document quality and available language data.
- Complex tables, mathematical expressions, and document layouts may not be extracted perfectly.
- AI-generated answers may be incomplete or inaccurate.
- Retrieval quality depends on document extraction, chunking, embedding quality, and lexical relevance.
- Large local models may require significant RAM or GPU memory; multiple models may trigger eviction and reloading.
- Cloud AI providers require network access and may incur usage costs.
- Switching embedding models requires reindexing and may require a vector schema migration.
- Ingestion events are delivered at-least-once. Dead-lettered messages are replayed manually only.
- Stall recovery cannot tell a slow, healthy stage from a lost event. A stage slower than `INGESTION_STALL_THRESHOLD` is re-driven, which repeats expensive work, and can eventually be failed. See [Stalled job recovery](#stalled-job-recovery).
- AMD GPU acceleration under WSL2 depends on hardware and runtime compatibility.

---

## 🔮 Future Development

HexaDocs aims to evolve beyond traditional Retrieval-Augmented
Generation (RAG) into a comprehensive document intelligence
platform capable of understanding, extracting, analyzing, and
acting on information contained within documents.

Future development focuses on:

- Receipt-specific processing in the receipt branch of the document-type routing.
- Structured information extraction from receipts and invoices.
- Financial analytics and reporting.
- AI tool calling and Model Context Protocol (MCP) integration.
- Automated document-based workflows and notifications.

For more information about planned capabilities and the project's
long-term direction, see the [Development Roadmap](docs/ROADMAP.md).

---

## 📜 License

HexaDocs is licensed under the MIT License with the Commons Clause restriction.

See the repository's license terms for details.