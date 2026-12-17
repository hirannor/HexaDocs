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

## Test quality

Adapted from the `tdd` skill in [mattpocock/skills](https://github.com/mattpocock/skills) (commit `61703f8`, MIT, Copyright (c) 2026 Matt Pocock).

- Test behaviour through the public interface: the aggregate's methods, the use case, the port the adapter implements. A test that breaks on a refactoring without a behaviour change is coupled to implementation details.
- Expected values come from an independent source (a literal, a worked example, the documented contract), never recomputed the way the code computes them.
- A stub returns, throws or records only what the real collaborator can, for example the `true`/`false` contract of the `IngestionJob.mark…()` transitions or the exceptions a port's adapter actually throws.
- Domain and application tests mock only outbound ports, domain repository interfaces and `infrastructure` abstractions (`MessagePublisher`). Prefer real aggregates, value objects and domain logic to mocks of them.
- Adapter and infrastructure tests may mock technical or framework collaborators (`ChatClient`, `OcrEngine`, `RabbitTemplate`, Spring Data repositories) where running the real one needs infrastructure the unit tests don't have.
