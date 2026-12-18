# 🏗️ HexaDocs — Architecture

How HexaDocs is structured: Hexagonal Architecture with Domain-Driven Design, the package responsibilities, the components and their adapters, adapter selection, and the event-driven pipeline.

[← Back to the README](../README.md)

## Contents

- [Principles](#principles)
- [Packages](#packages)
- [Components](#components)
- [Adapter selection](#adapter-selection)
- [Event-driven design](#event-driven-design)

## Principles

HexaDocs follows **Hexagonal Architecture (Ports and Adapters)** combined with **Domain-Driven Design**. Business logic is separated from infrastructure, so external technologies can be replaced without changing the core.

- **Dependency direction:** `adapter → application → domain`. Every layer may use `infrastructure`. `application` never imports `adapter`, and `domain` has no framework imports.
- **Ports:** the application defines use-case interfaces (inbound ports) and outbound ports; adapters implement or call them. Spring AI, JPA, AMQP, PDFBox and Tesseract types live only in adapters.
- **Use cases are entry points.** Only inbound adapters, event handlers and the stall recovery scheduler call them. Application services never call a use case or another service; they use domain repositories, aggregate behaviour, outbound ports and focused internal components. `ApplicationLayerArchitectureTest` enforces this.
- **Adapters never depend on each other.** When an adapter needs something another adapter provides, it uses an interface from `infrastructure` (for example `OutboxRepository`, `OcrEngine`).

## Packages

Base package `io.github.hirannor.hexadocs`:

| Package | Responsibility |
|---|---|
| `domain` | Aggregates (`Document`, `IngestionJob`, `KnowledgeBase`, `Conversation`, `Receipt`, `ProductMapping` with the `ProductCategory` reference data in `domain.product`), value objects, domain events, business rules and repository interfaces |
| `application` | Use cases (inbound ports), outbound ports with their DTOs, application services, processing strategies and event handlers that orchestrate the pipeline |
| `adapter` | Inbound adapters (REST, WebSocket, GUI, RabbitMQ listener) and outbound adapters (AI, persistence, messaging, media type detection, text extraction, OCR, chunking, query classification, file storage) |
| `infrastructure` | Shared building blocks and technical interfaces: `AggregateRoot`, `Command`, `DomainEvent`, `ApplicationEvent`, `Message`, `MessagePublisher`, the transactional outbox's `OutboxRepository`, and `OcrEngine` |

### Spring AI adapter packages

`adapter.ai` groups its classes by the application context each one serves. `SpringAiConfiguration` (its component scan covers every subpackage) and `SpringAiConfigurationProperties` stay in the root.

| Package | Classes | Serves |
|---|---|---|
| `adapter.ai.chat` | `SpringAiLlmClient`, `SpringAiQueryRewriter`, `SpringAiConversationMemory` | Answer generation, query rewriting, conversation memory |
| `adapter.ai.prompt` | `ClasspathPromptProvider`, `DefaultChatPromptFactory` | Prompt loading and chat prompt construction |
| `adapter.ai.retrieval` | `SpringAiKnowledgeStore`, `SpringAiPgVectorDocumentContentReader`, `Bm25Search`, `ReciprocalRankFusion` and their result records | Vector and hybrid search, document content reading |
| `adapter.ai.document` | `SpringAiDocumentClassifier` | Document classification |
| `adapter.ai.receipt` | `SpringAiReceiptExtractor`, `SpringAiProductNormalizer` | Structured receipt extraction, product normalization and categorization |
| `adapter.ai.vectorstore` | `VectorStoreConfigurationVerifier`, `VectorStoreConfigurationCheck` | Startup check of the embedding, `vector_store` and hybrid settings ([Configuration](CONFIGURATION.md#startup-checks)) |

## Components

```mermaid
flowchart TB
    UI[Web UI]
    RABBIT_IN[RabbitMQ]

    subgraph Inbound["Inbound Adapters"]
        REST[REST]
        STOMP[WebSocket / STOMP]
        CONSUMER[Message Consumer]
    end

    subgraph Core["Application Core"]
        EVENTS[Spring Event Bus]
        HANDLER[Event Handlers]
        UC[Use Cases]
        APP[Application Services]
        STRATEGY[Processing Strategies by Document Type]
        DOM[Domain Model]
        PORTS[Outbound Ports]
        RECOVERY[Stalled Job Recovery Scheduler]

        EVENTS --> HANDLER
        HANDLER --> UC
        UC --> APP
        APP --> STRATEGY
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
        AI[Spring AI Chat and Embeddings]
        RETRIEVAL[Vector / Hybrid Retrieval]
        DOC_CLASSIFIER[AI Document Classifier]
        RECEIPT_EXTRACTOR[AI Receipt Extractor]
        PRODUCT_NORMALIZER[AI Product Normalizer]
        DETECTION[Media Type Detection]
        NLP[NLP Chunking]
        PDF[PDF Extraction]
        IMAGE[Image Extraction and Preprocessing]
        TESS[Tesseract OCR Engine]
        FILE[File Storage]
        MSG[RabbitMQ Message Publisher]
        RELAY[Outbox Relay and Cleanup]
        DB[JPA Persistence incl. Outbox]
        CLASSIFICATION[Rule-Based Query Classifier]
        WS[WebSocket Answer Publisher]
    end

    UI --> REST
    UI --> STOMP
    REST --> UC
    STOMP --> UC

    RABBIT_IN --> CONSUMER
    CONSUMER --> EVENTS
    CONSUMER -.->|rejected after retries or unconvertible| DLQ[Dead-Letter Queue]

    APP --> PUBLISHER_API
    PUBLISHER_API --- MSG
    MSG -->|ingestion events| OUTBOX_API
    RELAY --> OUTBOX_API
    OUTBOX_API --- DB

    PORTS ---|LlmClient, KnowledgeStore, ConversationMemory, QueryRewriter| AI
    PORTS --- RETRIEVAL
    PORTS ---|DocumentClassifier| DOC_CLASSIFIER
    PORTS ---|ReceiptExtractor| RECEIPT_EXTRACTOR
    PORTS ---|ProductNormalizer| PRODUCT_NORMALIZER
    PORTS --- DETECTION
    PORTS --- NLP
    PORTS --- PDF
    PORTS --- IMAGE
    PORTS --- FILE
    PORTS --- DB
    PORTS --- CLASSIFICATION
    PORTS --- WS

    AI --> OLLAMA[Ollama]
    AI --> OPENAI[OpenAI API]
    DOC_CLASSIFIER -->|chat model| AI
    RECEIPT_EXTRACTOR -->|chat model, structured output| AI
    PRODUCT_NORMALIZER -->|chat model, structured output| AI
    RETRIEVAL --> VECTOR[pgvector]
    RETRIEVAL --> BM25[ParadeDB / BM25]
    VECTOR --> PG[(PostgreSQL)]
    BM25 --> PG
    DETECTION --> TIKA[Apache Tika]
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

    class REST,STOMP,CONSUMER inbound
    class EVENTS,HANDLER,UC,APP,STRATEGY,DOM,PORTS,RECOVERY core
    class PUBLISHER_API,OUTBOX_API,OCR_API shared
    class AI,RETRIEVAL,DOC_CLASSIFIER,RECEIPT_EXTRACTOR,PRODUCT_NORMALIZER,DETECTION,NLP,PDF,IMAGE,TESS,FILE,MSG,RELAY,DB,CLASSIFICATION,WS outbound
    class UI,UI_OUT,RABBIT_IN,RABBIT_OUT,DLQ,OLLAMA,OPENAI,VECTOR,BM25,TIKA,ICU,PDFBOX,OCR,FS,PG external

    style Inbound fill:#172638,stroke:#60a5fa,color:#ffffff
    style Core fill:#251d38,stroke:#a78bfa,color:#ffffff
    style Shared fill:#2e2112,stroke:#f59e0b,color:#ffffff
    style Outbound fill:#142e26,stroke:#34d399,color:#ffffff
```

| Component | Implementation | Port or interface |
|---|---|---|
| Spring AI chat and embeddings | `SpringAiLlmClient`, `SpringAiKnowledgeStore`, `SpringAiConversationMemory`, `SpringAiQueryRewriter`, `SpringAiPgVectorDocumentContentReader`, `DefaultChatPromptFactory`, `ClasspathPromptProvider` | `LlmClient`, `KnowledgeStore`, `ConversationMemory`, `QueryRewriter`, `DocumentContentReader`, `ChatPromptFactory`, `PromptProvider` |
| Hybrid retrieval | `Bm25Search`, `ReciprocalRankFusion` inside `SpringAiKnowledgeStore` | `KnowledgeStore` |
| AI document classifier | `SpringAiDocumentClassifier` | `DocumentClassifier` |
| AI receipt extractor | `SpringAiReceiptExtractor` | `ReceiptExtractor` |
| AI product normalizer | `SpringAiProductNormalizer` | `ProductNormalizer` |
| Media type detection | `TikaMediaTypeDetector` | `MediaTypeDetector` |
| PDF extraction | `HybridPdfTextExtractor` | `TextExtractor` (selected by media type) |
| Image extraction | `OcrImageTextExtractor`, `ImagePreprocessor` | `TextExtractor` |
| OCR | `TesseractOcrEngine` | `OcrEngine` (`infrastructure`) |
| Chunking | `NlpTextChunker` | `TextChunker` |
| Query classification | `RuleBasedQueryClassifier` | `QueryClassifier` |
| File storage | `LocalFileSystemDocumentStorage` | `DocumentStorage` |
| Persistence | JPA repositories (`Jpa…Repository`), Liquibase | domain repositories, `DocumentTextStorage`, `OutboxRepository` (`infrastructure`) |
| Messaging | `RabbitMqMessagePublisher`, `OutboxRelay`, `OutboxCleanup`, `RabbitMqMessageListener` | `MessagePublisher` (`infrastructure`) |
| WebSocket answers | `WebSocketAnswerPublisher` | `AnswerPublisher` |

## Adapter selection

The root component scan excludes `adapter..*`. Every outbound adapter has an `XConfiguration` class (`@Configuration @ComponentScan @ConditionalOnProperty("adapter.<kind>" = "<impl>")`), which `HexaDocsApplication` imports. The adapter is active only when its selector under `adapter:` in `application.yaml` names it. Each selector has exactly one implementation today; the full list is in [Configuration](CONFIGURATION.md#adapter-selectors). The web adapters (REST, WebSocket, GUI) are imported without a selector.

Some adapters depend on an interface that another adapter provides:

- The RabbitMQ messaging adapter needs an `OutboxRepository` bean, provided by the JPA persistence adapter.
- The PDF and image extraction adapters need an `OcrEngine` bean, provided by the Tesseract OCR adapter.

## Event-driven design

The pipeline stages run asynchronously and talk only through events. Services publish through `MessagePublisher`; the RabbitMQ adapter delivers the events, and the listener hands them to Spring's `ApplicationEventPublisher`, whose `@EventListener` handlers call the next stage's use case. Each stage catches its own failures and publishes a `…Failed` event, so every job ends `COMPLETED` or `FAILED`.

- **Ingestion chain:** `DocumentRegistered → IngestionJobStarted → DocumentTextExtracted → DocumentClassified → processing by document type → [RECEIPT: ReceiptProcessingRequested → ReceiptExtracted] → DocumentVectorIndexed → job COMPLETED`, with a `…Failed` event at every stage. Details: [Ingestion](INGESTION.md#pipeline-overview).
- **Processing by document type:** one `DocumentProcessingStrategy` per `DocumentType` (`GENERAL`, `RECEIPT`), checked at startup. The receipt strategy hands over to the receipt context by event (`ReceiptProcessingRequested`).
- **Reliable delivery:** ingestion events go through a transactional outbox, failed messages are dead-lettered, and stalled jobs are re-driven. Details: [Event Delivery](EVENT-DELIVERY.md).
