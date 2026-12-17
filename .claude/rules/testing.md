---
paths:
  - "src/test/**"
---

# Testing (recommended conventions — all tests are plain unit tests so far)

These are recommendations, not existing patterns. Revisit them once real tests set a precedent.

- Use JUnit 5, AssertJ and Mockito, all available through `spring-boot-starter-test`. Don't add test dependencies without asking.
- Mirror the main package so package-private classes are reachable. Test classes are package-private and named `<Class>Test`.
- Prefer plain unit tests without a Spring context. The most valuable targets are pure logic:
  - aggregates (`IngestionJob` state transitions), ID/command records, and `Chunk`
  - `ReciprocalRankFusion`, `RuleBasedQueryClassifier`, `SpringAiQueryRewriter` sanitization (mock `ChatClient` or test through the port)
  - `NlpTextChunker` and `DefaultContextBuilder`
- Ask before adding `@SpringBootTest` or Testcontainers. A full context needs Postgres/ParadeDB, RabbitMQ, Ollama and Tesseract.
- Test fixtures for document ingestion: reuse `samples/hexadocs_rag_test.pdf` for PDF. Add small, synthetic, non-personal samples for new media or document types (for example JPEG/PNG receipts).
- Run with `./mvnw verify`.
