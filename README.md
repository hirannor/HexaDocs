# 📚 HexaDocs

[![CI](https://github.com/hirannor/HexaDocs/actions/workflows/ci.yaml/badge.svg?branch=main)](https://github.com/hirannor/HexaDocs/actions/workflows/ci.yaml)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](https://opensource.org/licenses/MIT)
[![Commons Clause](https://img.shields.io/badge/Commons-Clause-red.svg)](https://commonsclause.com/)

A **domain-driven, event-driven document intelligence system** built with **Hexagonal Architecture**, designed to support semantic document ingestion, embedding, retrieval, and AI-powered question answering using Retrieval-Augmented Generation (RAG).

---

## 🚀 Overview

HexaDocs transforms documents into searchable knowledge bases that users can interact with through natural language conversations.

The system combines document processing, semantic search, and locally hosted large language models to provide context-aware answers grounded in uploaded documents.

HexaDocs is designed around clean architecture principles, strong domain modeling, asynchronous event-driven workflows, and interchangeable infrastructure components.

![HexaDocs application](images/app.png)

---

## 🧩 Core Capabilities

### 📄 Document Ingestion

- PDF document upload and processing
- Hybrid text extraction using Apache PDFBox and Tesseract OCR
- Page-level OCR fallback for missing or corrupted text layers
- NLP-based semantic chunking
- Token-aware chunk sizing and overlap
- Asynchronous document processing

### 🧠 Embeddings

- Local embedding generation using Ollama
- Vector persistence using PostgreSQL and pgvector
- Knowledge Base-specific document indexing

### 🔎 Semantic Search

- Query embedding generation
- Vector similarity search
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
- Decoupled document ingestion and embedding workflows
- Event-driven communication between processing stages

### 🔒 Local Processing

- Locally hosted AI models
- Local document storage
- Local embedding generation and inference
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
| `infrastructure` | Shared abstractions, reusable building blocks, and cross-cutting technical foundations |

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

        EVENTS --> HANDLER
        HANDLER --> UC
        UC --> APP
        APP --> DOM
        APP --> PORTS
    end

    subgraph Outbound["Outbound Adapters"]
        AI[Spring AI]
        NLP[NLP Chunking]
        PDF[PDF Extraction]
        FILE[File Storage]
        MSG[Message Publisher]
        DB[Persistence]
        CLASSIFICATION[Query Classifier]
        WS[WebSocket]
    end

    UI --> REST
    REST --> UC

    RABBIT_IN --> CONSUMER
    CONSUMER --> EVENTS

    PORTS --- AI
    PORTS --- NLP
    PORTS --- PDF
    PORTS --- FILE
    PORTS --- MSG
    PORTS --- DB
    PORTS --- CLASSIFICATION
    PORTS --- WS

    AI --> OLLAMA[Ollama]
    AI --> VECTOR[(pgvector)]
    NLP --> ICU[ICU4J / JTokkit]
    PDF --> PDFBOX[Apache PDFBox]
    PDF --> OCR[Tesseract OCR]
    FILE --> FS[(File System)]
    MSG --> RABBIT_OUT[RabbitMQ]
    DB --> PG[(PostgreSQL)]
    WS --> UI_OUT[Web UI]

    classDef inbound fill:#1e3a5f,stroke:#60a5fa,color:#ffffff
    classDef core fill:#3b2d63,stroke:#a78bfa,color:#ffffff
    classDef outbound fill:#164e3e,stroke:#34d399,color:#ffffff
    classDef external fill:#334155,stroke:#94a3b8,color:#ffffff

    class REST,CONSUMER inbound
    class EVENTS,HANDLER,UC,APP,DOM,PORTS core
    class AI,NLP,PDF,FILE,MSG,DB,CLASSIFICATION,WS outbound
    class UI,UI_OUT,RABBIT_IN,RABBIT_OUT,OLLAMA,VECTOR,ICU,PDFBOX,OCR,FS,PG external

    style Inbound fill:#172638,stroke:#60a5fa,color:#ffffff
    style Core fill:#251d38,stroke:#a78bfa,color:#ffffff
    style Outbound fill:#142e26,stroke:#34d399,color:#ffffff

```

---

## 🛠️ Technology Stack

| Technology | Purpose |
|---|---|
| Java | Backend development |
| Spring Boot | Application framework |
| Spring AI | AI model and vector store integration |
| Spring Data JPA | Relational persistence |
| PostgreSQL | Database |
| pgvector | Vector storage and similarity search |
| RabbitMQ | Asynchronous messaging |
| Ollama | Local AI model inference |
| Apache PDFBox | PDF text extraction |
| Tesseract OCR | Optical character recognition |
| ICU4J | Language-aware text segmentation |
| JTokkit | Token estimation |
| Docker Compose | Containerized deployment |

---

## 🤖 AI Models

HexaDocs uses separate models for different responsibilities.

| Responsibility | Model |
|---|---|
| Answer generation | `qwen2.5:14b` |
| Query rewriting | `mistral` |
| Embedding generation | `nomic-embed-text` |

The models are hosted locally using Ollama.

Required models are downloaded automatically by the Ollama initialization service during Docker Compose startup.

The answer generation and embedding models can be configured through the application configuration.

---

## 🔄 Processing Workflow

### Document Ingestion

```text
PDF Upload
    ↓
Text Extraction
    ↓
OCR Fallback (if required)
    ↓
Text Normalization
    ↓
Semantic Chunking
    ↓
Embedding Generation
    ↓
Vector Storage
```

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
    │   Semantic Search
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

---

## 📦 Prerequisites

For containerized deployment:

- Docker Engine or Docker Desktop
- Docker Compose v2
- Sufficient RAM and disk space for local AI models
- A compatible GPU and drivers for optional hardware acceleration

GPU acceleration is recommended for larger language models but is not required.

Hardware requirements depend on the selected models, context length, and available system resources.

---

## 🐳 Running the System

HexaDocs provides multiple Docker Compose configurations for different hardware environments.

The base configuration starts the application and its required infrastructure:

- HexaDocs application
- PostgreSQL with pgvector
- RabbitMQ
- Ollama
- Ollama model initialization service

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
| `postgres_data` | Database records and document vectors |
| `ollama_data` | Downloaded AI models |
| `documents_data` | Uploaded documents |

> Running `docker compose down -v` removes the associated named volumes and may permanently delete stored documents, database records, and downloaded models.

---

## 🧪 OCR — Tesseract Setup

HexaDocs uses Tesseract OCR as a fallback mechanism for PDF pages when embedded text layers are missing or corrupted.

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
- [Sample Test Document](docs/hexadocs_rag_test.pdf)

---

## 💬 Typical Workflow

1. Open http://localhost:8080
2. Create a Knowledge Base.
3. Upload one or more PDF documents.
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

- AI model selection
- LLM temperature and output token limits
- Vector search result limits
- Similarity thresholds
- Document storage
- Document extraction
- Text chunking
- OCR languages and extraction parameters
- Messaging and persistence adapters

Infrastructure configuration is managed through Docker Compose and application configuration properties.

---

## ⚠️ Limitations

- Document ingestion currently focuses on PDF files.
- OCR accuracy depends on document quality and available language data.
- Complex tables, mathematical expressions, and document layouts may not be extracted perfectly.
- AI-generated answers may be incomplete or inaccurate.
- Retrieval quality depends on document extraction, chunking, and embedding quality.
- Large models may require significant RAM or GPU memory.
- AMD GPU acceleration under WSL2 depends on hardware and runtime compatibility.

---

## 📜 License

HexaDocs is licensed under the MIT License with the Commons Clause restriction.

See the repository's license terms for details.
