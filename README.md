# 📚 HexaDocs

[![CI](https://github.com/hirannor/HexaDocs/actions/workflows/ci.yaml/badge.svg?branch=main)](https://github.com/hirannor/HexaDocs/actions/workflows/ci.yaml)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](https://opensource.org/licenses/MIT)
[![Commons Clause](https://img.shields.io/badge/Commons-Clause-red.svg)](https://commonsclause.com/)

HexaDocs turns your documents into knowledge bases you can talk to. Upload PDFs, scans or photos of receipts. HexaDocs extracts their text (with OCR where needed), classifies them, stores the printed values of receipts in relational tables with every item normalized and categorized, and indexes everything for semantic and hybrid search. You then ask questions in natural language and get answers grounded in your documents, with source references. It runs fully locally with Ollama, or with OpenAI. Under the hood it is an event-driven document intelligence service built with Hexagonal Architecture and Domain-Driven Design.

![HexaDocs application](images/app.png)

## Contents

- [Key features](#key-features)
- [Technology stack](#technology-stack)
- [Architecture overview](#architecture-overview)
- [Quick start](#quick-start)
- [Typical workflow](#typical-workflow)
- [Documentation](#documentation)
- [Project status](#project-status)
- [Limitations](#limitations)
- [License](#license)

## Key features

**Document ingestion** ([details](docs/INGESTION.md))
- PDF, JPEG and PNG upload, with the media type detected from the file content
- PDF text layer with per-page Tesseract OCR fallback. Images are preprocessed (orientation, shadows, upscaling, deskewing) and OCR-ed
- AI document classification into `GENERAL` or `RECEIPT`, and processing selected by document type
- Structured receipt extraction: merchant, date, line items, discounts, taxes and total copied into relational tables, never calculated by the model
- Deterministic receipt validation: required fields, plausible date and reconciliation of line totals, adjustments, taxes and total, stored as `VALID` or `NEEDS_REVIEW` with findings
- Deterministic duplicate receipt detection within a knowledge base: an identical file is a `CONFIRMED` duplicate, a different file with matching receipt data a `SUSPECTED` one; both keep their document and refer to the original, and a `CONFIRMED` duplicate is not indexed again for chat
- Manual review of receipts in the workspace: list receipts that need review or are suspected duplicates, correct the extracted data (validation re-runs), change a line item's category (it updates the reusable mapping) and confirm or dismiss suspected duplicates ([details](docs/INGESTION.md#receipt-review-and-correction))
- Product normalization and categorization of receipt items: a generic product name and a category from a fixed reference set, resolved from reusable mappings first and by the chat model only for unknown printed names, whose results become new mappings
- NLP sentence chunking, embeddings with Ollama or OpenAI, pgvector and optional BM25 indexing
- Live upload progress per document

**Question answering** ([details](docs/RETRIEVAL-AND-CHAT.md))
- Retrieval-Augmented Generation scoped to one knowledge base, with `[Source N, Page P]` references
- Vector search or hybrid search (pgvector + ParadeDB BM25, Reciprocal Rank Fusion)
- Conversation memory and rewriting of follow-up questions into standalone questions
- Document-wide summaries and analysis across several context windows
- An explicit "I don't know" when the documents don't contain the answer

**Reliable processing** ([details](docs/EVENT-DELIVERY.md))
- Asynchronous, event-driven pipeline over RabbitMQ
- Transactional outbox for ingestion events: never sent for a rolled-back change, never lost for a committed one
- Dead-letter queue, idempotent consumers and recovery of stalled ingestion jobs

**Local or cloud AI** ([details](docs/CONFIGURATION.md#ai-provider-profiles))
- Fully local inference and embeddings with Ollama (the default), or OpenAI
- Chat and embedding providers chosen independently

## Technology stack

| Technology | Purpose |
|---|---|
| Java 25, Spring Boot 4 | Application framework (web MVC, WebSocket/STOMP, Thymeleaf, Data JPA, AMQP) |
| Spring AI | Chat, embedding and vector store integration |
| PostgreSQL (ParadeDB image), Liquibase | Relational data, transactional outbox, schema migrations |
| pgvector, ParadeDB `pg_search` | Vector similarity search (HNSW, cosine) and BM25 lexical search |
| RabbitMQ | Asynchronous messaging with publisher confirms and dead-lettering |
| Ollama, OpenAI API | Local or cloud models for chat and embeddings |
| Apache Tika, Apache PDFBox, Tesseract OCR (Tess4J) | Media type detection, PDF text extraction, OCR |
| ICU4J, JTokkit | Language-aware sentence segmentation and token counting |
| Vanilla ES modules, STOMP.js | Web UI without a build step |
| Docker Compose | Containerized deployment on CPU, NVIDIA or AMD GPUs |

## Architecture overview

HexaDocs follows Hexagonal Architecture (Ports and Adapters) with Domain-Driven Design. Dependencies point inwards: `adapter → application → domain`, and every layer may use `infrastructure`.

| Package | Responsibility |
|---|---|
| `domain` | Aggregates, value objects, domain events, business rules and repository interfaces |
| `application` | Use cases, outbound ports, application services and pipeline orchestration |
| `adapter` | REST, WebSocket, GUI and RabbitMQ inbound adapters; AI, persistence, messaging, extraction, OCR, chunking and storage outbound adapters |
| `infrastructure` | Shared building blocks, `MessagePublisher`, the outbox's `OutboxRepository` and `OcrEngine` |

```mermaid
flowchart LR
    UI[Web UI]

    subgraph Inbound["Inbound Adapters"]
        WEB[REST / WebSocket]
        CONSUMER[RabbitMQ Consumer]
    end

    subgraph Core["Application Core"]
        UC[Use Cases and Event Handlers]
        DOM[Domain Model]
    end

    subgraph Outbound["Outbound Adapters"]
        AI[Spring AI: chat, embeddings, classifier, receipt extractor, product normalizer]
        EXTRACT[Extraction and OCR]
        DB[JPA Persistence and Outbox]
        MSG[RabbitMQ Publisher and Outbox Relay]
    end

    UI --> WEB --> UC
    CONSUMER --> UC
    UC --> DOM
    UC --> AI
    UC --> EXTRACT
    UC --> DB
    UC --> MSG
    MSG --> RABBIT[RabbitMQ]
    RABBIT --> CONSUMER
    AI --> MODELS[Ollama / OpenAI]
    DB --> PG[(PostgreSQL + pgvector + BM25)]
    EXTRACT --> TESS[PDFBox / Tesseract]

    classDef inbound fill:#1e3a5f,stroke:#60a5fa,color:#ffffff
    classDef core fill:#3b2d63,stroke:#a78bfa,color:#ffffff
    classDef outbound fill:#164e3e,stroke:#34d399,color:#ffffff
    classDef external fill:#334155,stroke:#94a3b8,color:#ffffff

    class WEB,CONSUMER inbound
    class UC,DOM core
    class AI,EXTRACT,DB,MSG outbound
    class UI,RABBIT,MODELS,PG,TESS external

    style Inbound fill:#172638,stroke:#60a5fa,color:#ffffff
    style Core fill:#251d38,stroke:#a78bfa,color:#ffffff
    style Outbound fill:#142e26,stroke:#34d399,color:#ffffff
```

The full component diagram, the ports and the adapter selection are in [Architecture](docs/ARCHITECTURE.md).

## Quick start

Requires Docker with Docker Compose v2 and enough RAM and disk space for the local models (see [Deployment](docs/DEPLOYMENT.md#prerequisites)).

```bash
git clone https://github.com/hirannor/HexaDocs.git
cd HexaDocs
cp .env.example .env          # set POSTGRES_PASSWORD; adjust models or providers if needed
docker compose up -d          # CPU; GPU overlays: docs/DEPLOYMENT.md
```

The first start builds the application image and downloads the configured Ollama models, which can take a while. Then open <http://localhost:8080>.

- GPU acceleration (NVIDIA, AMD on Linux, AMD on Windows/WSL2): [Deployment](docs/DEPLOYMENT.md#starting-the-stack)
- OpenAI instead of local models: [AI provider profiles](docs/CONFIGURATION.md#ai-provider-profiles)
- Building and running from source or the IDE: [Development](docs/DEVELOPMENT.md)

## Typical workflow

1. Open <http://localhost:8080>.
2. Create a knowledge base.
3. Upload one or more PDF, JPEG or PNG documents.
4. Wait until each document shows "Ready to ask about".
5. Create a conversation.
6. Ask questions, for example "What are the main topics covered in this document?", "Summarize the entire document." or a follow-up such as "Can you explain that in more detail?"
7. For receipts, open **Receipts** to review the ones validation flagged or duplicate detection suspects, and correct their data.

## Documentation

| Document | Contents |
|---|---|
| [Architecture](docs/ARCHITECTURE.md) | Hexagonal architecture, packages, component diagram, adapter selection, event-driven design |
| [Ingestion](docs/INGESTION.md) | Upload, media types, progress states, text extraction and OCR, image preprocessing, document classification, receipt extraction, validation, duplicate detection and product normalization, chunking and indexing |
| [Retrieval and Chat](docs/RETRIEVAL-AND-CHAT.md) | Query classification and rewriting, vector and hybrid retrieval, document-wide analysis, conversation memory |
| [Event Delivery](docs/EVENT-DELIVERY.md) | Transactional outbox, routing, delivery guarantees, dead-lettering, [queue migration](docs/EVENT-DELIVERY.md#queue-migration-for-existing-rabbitmq-data), [DLQ replay](docs/EVENT-DELIVERY.md#replaying-dead-lettered-messages-manual), stalled job recovery |
| [Configuration](docs/CONFIGURATION.md) | Every setting with its default, precedence, local vs. Docker Compose, AI provider profiles |
| [Deployment](docs/DEPLOYMENT.md) | Docker Compose on CPU, NVIDIA and AMD, GPU verification, volumes, lifecycle commands |
| [Development](docs/DEVELOPMENT.md) | Build and tests, CI, running from the IDE, Tesseract setup, pre-release schema policy, where to document what |
| [RAG Evaluation](docs/RAG-EVALUATION.md) | Regression suites with the [sample manual](samples/hexadocs_rag_test.pdf) and the receipt samples |
| [OCR Preprocessing](docs/OCR-PREPROCESSING.md) | How the image preprocessing steps were measured and chosen |
| [Roadmap](docs/ROADMAP.md) | Planned development phases |

## Project status

HexaDocs is under active development and not released yet. Only implemented capabilities are described above; everything else is planned in the [roadmap](docs/ROADMAP.md).

| Phase | Status |
|---|---|
| 1 – Multi-format document ingestion | Done |
| 2 – Intelligent document classification | Done (support for further document types planned) |
| 3 – Structured document intelligence | Done for receipts: extraction, storage, validation, duplicate detection, product normalization, categorization, reusable mappings and manual review (support for further document types planned) |
| 4 – Structured analytics | Planned |
| 5 – AI tool calling and MCP integration | Planned |
| 6 – Automated reporting and workflows | Planned |

## Limitations

- **Ingestion:** PDF, JPEG and PNG only. OCR quality depends on the image and the language data; blur, perspective distortion and complex layouts are recognized poorly. Classification knows only `GENERAL` and `RECEIPT`, and receipt validation checks that figures agree with each other, not that they are right, a re-photographed receipt is recognized as a suspected duplicate only if the same values are extracted, and a wrong AI product mapping is reused until its category is corrected in the receipt review ([details](docs/INGESTION.md#limitations)).
- **Answers:** AI-generated answers may be incomplete or inaccurate, and retrieval quality depends on extraction, chunking and embeddings. Receipts are answered from their OCR text, and questions across several receipts can mix them up or invent cross-currency totals ([details](docs/RETRIEVAL-AND-CHAT.md#limitations)).
- **Models:** large local models need significant RAM or GPU memory; cloud providers need network access and may incur costs. Changing the embedding model requires re-indexing ([details](docs/CONFIGURATION.md#openai-chat-and-embeddings)).
- **Operations:** events are delivered at least once, dead-lettered messages are replayed manually, stall recovery cannot tell a slow stage from a lost event, and the broker is a single node ([details](docs/EVENT-DELIVERY.md#limitations)).
- **Hardware:** AMD GPU acceleration under WSL2 is experimental ([details](docs/DEPLOYMENT.md#limitations)).

## License

HexaDocs is licensed under the MIT License with the Commons Clause restriction. See the repository's license terms for details.
