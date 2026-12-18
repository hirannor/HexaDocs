# 🗺️ HexaDocs — Development Roadmap

The planned development of HexaDocs, phase by phase, with the completion status of every item. Implemented capabilities are described in the [README](../README.md) and the documents it links to.

[← Back to the README](../README.md)

## Contents

- [Vision](#vision)
- [Architectural Direction](#architectural-direction)
- [Development Roadmap](#development-roadmap)
- [Target Document Processing Architecture](#target-document-processing-architecture)

## Vision

HexaDocs aims to evolve from a Retrieval-Augmented Generation
(RAG) application into a comprehensive, AI-powered document
intelligence platform.

Beyond retrieving information and answering questions, the
system should be capable of understanding document types,
extracting structured information, performing deterministic
analytics, and executing document-related workflows through
AI-powered tools.

The platform will continue to prioritize local execution,
data privacy, configurable AI providers, and maintainable
software architecture.

## Architectural Direction

Future development will build upon the existing Hexagonal
Architecture, Domain-Driven Design, and event-driven processing
model.

All uploaded files will continue to be represented as documents,
regardless of their underlying file format or business purpose.

Document processing will distinguish between:

- Media type: determines how document content is extracted.
- Document type: determines how extracted content is processed.

Specialized processing capabilities will complement the existing
RAG pipeline rather than replace it.

Structured information will be stored in relational tables,
while unstructured information will remain accessible through
semantic and hybrid retrieval.

## Development Roadmap

### Phase 1 – Multi-Format Document Ingestion

Extend the existing document ingestion pipeline to support
additional file formats.

- [x] Content-based MIME type detection.
- [x] JPEG and PNG image upload support.
- [x] Media-type-based text extraction strategies.
- [x] Shared OCR processing infrastructure.
- [x] Image preprocessing and OCR optimization.
- [x] Preserve existing PDF extraction behavior.

### Phase 2 – Intelligent Document Classification

Introduce automatic classification of extracted document content
to enable specialized document processing.

- [x] AI-powered document classification.
- [x] Document type representation within the domain model.
- [x] Document-type-based processing strategies.
- [x] General document processing.
- [x] Receipt-specific document processing. (Structured receipt extraction,
  then indexing through the RAG pipeline unless disabled.)
- [ ] Support for additional document types in the future.

### Phase 3 – Structured Document Intelligence

Introduce structured information extraction alongside the
existing document indexing and retrieval capabilities.

The initial focus will be receipt processing.

- [x] AI-powered structured receipt extraction.
- [x] Merchant and purchase information extraction.
- [x] Receipt item and quantity extraction.
- [x] Price, discount, and total amount extraction.
- [ ] Product name normalization.
- [ ] Automatic product categorization.
- [x] Structured data validation.
- [x] Duplicate receipt detection.
- [x] Relational persistence of extracted information.
- [ ] Manual review and correction of extracted data.
- [ ] Reusable product classification mappings.

Structured extraction should remain extensible to additional
document types, such as invoices and bank statements.

### Phase 4 – Structured Analytics

Enable deterministic analytics over extracted document data.

Financial calculations will be performed using relational
database queries rather than vector retrieval or LLM-generated
calculations. Receipts marked as confirmed duplicates
(`HEX_RECEIPTS.DUPLICATE_STATUS = 'CONFIRMED'`) are left out;
suspected duplicates count until a review resolves them.

- [ ] Total spending calculations.
- [ ] Average transaction amount calculations.
- [ ] Spending by product category.
- [ ] Spending by merchant.
- [ ] Product-level spending analysis.
- [ ] Monthly and yearly spending summaries.
- [ ] Spending comparison across time periods.
- [ ] Purchase frequency analysis.

### Phase 5 – AI Tool Calling and MCP Integration

Extend conversational AI with the ability to invoke application
capabilities through structured tools.

- [ ] Spring AI tool calling integration.
- [ ] Business-oriented analytics tools.
- [ ] Model Context Protocol (MCP) server integration.
- [ ] Expose application capabilities to external MCP clients.
- [ ] Combine document retrieval with structured analytics.
- [ ] Context-aware tool selection.
- [ ] Tool execution validation and scope enforcement.

Tools will delegate to application use cases, preserving
architectural boundaries and keeping business logic independent
of AI frameworks and communication protocols.

### Phase 6 – Automated Reporting and Workflows

Introduce automated workflows based on extracted document
information.

- [ ] Structured spending report generation.
- [ ] AI-generated analytical summaries.
- [ ] Scheduled monthly financial reports.
- [ ] Email-based report delivery.
- [ ] Event-driven notifications.
- [ ] On-demand report generation through conversational AI.

## Target Document Processing Architecture

```mermaid
flowchart TD
    UPLOAD[Document Upload]
    MIME[Media Type Detection]
    PDF[PDF Text Extraction]
    IMAGE[Image OCR]
    TEXT[Extracted Document Content]
    CLASSIFIER[Document Classification]
    GENERAL[General Document Processing]
    RECEIPT[Receipt Processing]
    FUTURE[Future Document Processors]
    INDEX[Chunking and Embeddings]
    STRUCTURED[Structured Information Extraction]
    VALIDATION[Validation and Categorization]
    VECTOR[(Vector Store)]
    RELATIONAL[(Relational Storage)]
    RETRIEVAL[Hybrid Retrieval]
    ANALYTICS[Structured Analytics]
    TOOLS[AI Tool Calling / MCP]
    CHAT[Conversational AI]
    REPORTS[Automated Reports]

    UPLOAD --> MIME
    MIME -->|PDF| PDF
    MIME -->|Image| IMAGE

    PDF --> TEXT
    IMAGE --> TEXT

    TEXT --> CLASSIFIER

    CLASSIFIER -->|General| GENERAL
    CLASSIFIER -->|Receipt| RECEIPT
    CLASSIFIER -->|Other supported types| FUTURE

    GENERAL --> INDEX
    RECEIPT --> STRUCTURED
    FUTURE --> STRUCTURED

    RECEIPT -. Optional indexing .-> INDEX
    FUTURE -. Optional indexing .-> INDEX

    INDEX --> VECTOR

    STRUCTURED --> VALIDATION
    VALIDATION --> RELATIONAL

    VECTOR --> RETRIEVAL
    RELATIONAL --> ANALYTICS

    RETRIEVAL --> CHAT
    ANALYTICS --> TOOLS
    TOOLS --> CHAT
    ANALYTICS --> REPORTS
```