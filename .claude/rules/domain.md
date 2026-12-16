---
paths:
  - "src/main/java/**/hexadocs/domain/**"
  - "src/main/java/**/hexadocs/infrastructure/**"
---

# Domain and infrastructure building blocks

- Imports are limited to the JDK and `infrastructure`. No Spring, JPA, Jackson or Spring AI.
- Reference aggregate: `domain/ingestionjob/IngestionJob.java`.
  - Private final identity fields, with `Objects.requireNonNull` in the constructor.
  - Static `create(Command)` or `register(..)` factory, and `empty()` returning the builder (`XBuilder`, fluent setters).
  - State transitions guard the current state and throw `IllegalStateException` when the state is invalid.
  - Events are raised with `addEvent(XHappened.record(..))`.
- `Conversation` currently skips null checks and doesn't raise events. Prefer the `IngestionJob`/`KnowledgeBase` style for new aggregates.
- IDs: `record XId(UUID uniqueComponent)` that throws `IllegalArgumentException` on null, plus `from(String)`, `generate()` and `asText()`.
- Commands: `record X(CommandId id, …) implements Command` with `static issue(..)`.
- Domain events: `record X(MessageId id, …, Instant occurredAt) implements DomainEvent` with `static record(..)`.
- Repository interfaces (`save`, `findById → Optional`, `findBy…`, `existsBy…`) take and return domain types, not strings.
- Not found: `XNotFound extends RuntimeException` in the aggregate package (used by `KnowledgeBase` and `Conversation`).
- Planned (ROADMAP Phase 2+, not present yet): `DocumentType` and receipt-related aggregates. Add them as new aggregate packages, keep `Document` the entry point for every upload, and keep media type separate from document type.
