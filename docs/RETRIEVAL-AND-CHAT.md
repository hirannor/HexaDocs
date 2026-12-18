# 💬 HexaDocs — Retrieval and Chat

How HexaDocs answers a question: conversation memory, query classification and rewriting, vector and hybrid retrieval, document-wide analysis and answer generation.

[← Back to the README](../README.md)

## Contents

- [Question answering workflow](#question-answering-workflow)
- [Conversation memory](#conversation-memory)
- [Query classification](#query-classification)
- [Query rewriting](#query-rewriting)
- [Retrieval](#retrieval)
- [Hybrid retrieval prerequisites](#hybrid-retrieval-prerequisites)
- [Answer generation](#answer-generation)
- [Document-wide analysis](#document-wide-analysis)
- [Example questions](#example-questions)
- [Limitations](#limitations)

Settings are in [Configuration](CONFIGURATION.md#retrieval). Retrieval quality is checked with the [RAG evaluation](RAG-EVALUATION.md).

## Question answering workflow

A question belongs to a conversation, and a conversation belongs to one knowledge base. Every search is scoped to that knowledge base.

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

Questions arrive through the web UI over STOMP (`/app/chat.ask`, answers broadcast on `/topic/chat` with their `conversationId`) or through `POST /api/chat`. Each answer is also published as `AnswerGenerated`, which is sent directly to RabbitMQ ([routing](EVENT-DELIVERY.md#routing)).

## Conversation memory

Questions and answers are stored per conversation through Spring AI's JDBC session repository in PostgreSQL, so follow-up questions can refer to earlier turns ("How can I fix it?"). The memory feeds the query rewriter; the answer prompt itself is built from the retrieved context and the (rewritten) question.

## Query classification

The rule-based query classifier (`adapter.classification.query-classifier: rule-based`) decides between two query types:

| Query type | Matches | Handling |
|---|---|---|
| `DOCUMENT_WIDE` | Summary and overview requests ("Summarize the entire document", "What is this document about", a bare "Summarize"), and comprehensive requests ("List all …", "Create a complete …", "every section") | [Document-wide analysis](#document-wide-analysis) over every chunk of the knowledge base |
| `SPECIFIC` | Everything else | [Retrieval](#retrieval) of the most relevant chunks |

A question classified as `DOCUMENT_WIDE` is not rewritten. A rewritten question is classified again.

## Query rewriting

When the conversation already has messages, the query rewriter (`QUERY_REWRITER_MODEL`) turns the question into a standalone question from the last six conversation messages, so that retrieval works for follow-ups. The output is sanitized: empty or multi-line output, a result longer than `QUERY_REWRITER_MAX_QUERY_LENGTH`, growth beyond `QUERY_REWRITER_MAX_ADDITIONAL_CHARACTERS`, commentary, citations or an unexpected question format all fall back to the original question. Settings: [Configuration](CONFIGURATION.md#query-rewriting).

## Retrieval

The question is embedded with `EMBEDDING_QUERY_PREFIX` and searched in the knowledge base's chunks:

- **Vector-only** (`RETRIEVAL_HYBRID_ENABLED=false`): pgvector similarity search (cosine, HNSW) returns the best `RETRIEVAL_TOP_K` chunks above `RETRIEVAL_SIMILARITY_THRESHOLD`.
- **Hybrid** (`RETRIEVAL_HYBRID_ENABLED=true`, the default): a vector search and a ParadeDB BM25 search each return `RETRIEVAL_CANDIDATE_TOP_K` candidates, and Reciprocal Rank Fusion combines them (`1/(k + rank)` with `k = RETRIEVAL_RRF_RANK_CONSTANT`, ties broken by id) into the best `RETRIEVAL_TOP_K`. Vector search captures conceptual similarity, while BM25 improves retrieval of specific terms, identifiers, error codes and technical terminology.

The retrieved chunks are assembled into a context of at most 8,000 characters, ordered and each labelled `[Source N]` with its `[Page: …]`. Answers cite them as `[Source N, Page P]`; the source number identifies the context entry, not the PDF page.

## Hybrid retrieval prerequisites

Hybrid retrieval needs all three of:

1. PostgreSQL with ParadeDB's `pg_search` extension. The Compose stack uses the `paradedb/paradedb` image.
2. The BM25 schema from the Liquibase context `hybrid`: `HEXADOCS_LIQUIBASE_CONTEXTS=vector,hybrid`. It adds the `lexical_content` column to `vector_store` and the BM25 and knowledge-base indexes (`007-enable-bm25-search.xml`).
3. `RETRIEVAL_HYBRID_ENABLED=true`.

All three are the defaults in `application.yaml`, `.env.example` and Compose. Hybrid retrieval without the `pg_search` extension or the BM25 schema stops the startup with an error that names the settings; use vector-only search (`RETRIEVAL_HYBRID_ENABLED=false`, `HEXADOCS_LIQUIBASE_CONTEXTS=vector`) on a PostgreSQL without ParadeDB. See [startup checks](CONFIGURATION.md#startup-checks).

`lexical_content` is the stored chunk content without the literal prefix `search_document: `. Another `EMBEDDING_DOCUMENT_PREFIX` stays in the lexical content.

## Answer generation

The chat model (`CHAT_MODEL`, `CHAT_TEMPERATURE`, `CHAT_MAX_TOKENS`) answers from the constructed context only. If nothing relevant is retrieved, or the context does not contain the answer, the answer is the fallback sentence `I don't know based on the provided documents.` Answers cite the context sources they use as `[Source N, Page P]`.

## Document-wide analysis

For a `DOCUMENT_WIDE` question, all chunks of the knowledge base are read in document, page and chunk order and partitioned into context windows of at most 8,000 characters:

- **One window:** the answer is generated in a single call.
- **Several windows:** each window is analysed separately for evidence relevant to the question. Windows without relevant information are dropped, and the remaining analyses are synthesized into one answer.

## Example questions

- What are the main topics covered in this document?
- What are the specified operating requirements?
- Summarize the entire document.
- What are the differences between the described approaches?
- Can you explain that in more detail?

## Limitations

- AI-generated answers may be incomplete or inaccurate.
- Receipts are answered from their OCR text, not from the structured receipt data or its corrections. Questions across several receipts can mix them up, and a question about total spending can get an invented sum that adds or converts amounts in different currencies ([receipt suite baseline](RAG-EVALUATION.md#baseline-results)). Spending totals are planned as SQL analytics ([Roadmap](ROADMAP.md)).
- Retrieval quality depends on text extraction, chunking, embedding quality and lexical relevance.
- Query classification is rule-based and English-only; a document-wide request phrased differently is answered as a specific question.
- Document-wide analysis makes one model call per context window plus a synthesis call, so large knowledge bases are slow to summarize.
- Large local models need significant RAM or GPU memory; several models can cause eviction and reloading ([Deployment](DEPLOYMENT.md#model-memory-and-performance)). Cloud providers need network access and may incur costs.
