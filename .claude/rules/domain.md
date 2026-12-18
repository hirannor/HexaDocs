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
- `DocumentType` (`GENERAL`, `RECEIPT`) is a value on `Document`, separate from `DocumentMediaType`. `Document.register(..)` starts it as `GENERAL`, and `classifyAs(..)` records the classified type. The domain initializes it; the database column has no default.
- `IngestionJob` progress flags (`textExtracted`, `documentClassified`, `structuredDataStored`) are initialized by the domain; the first two drive `currentStage()`. The `mark…()` transitions are idempotent, are no-ops for a finished job, and return `true` only when they recorded the progress now. Callers apply a stage result and save the job only on `true`. `markDocumentClassified()` requires extracted text, and `markStructuredDataStored()` requires a classified document.
- `Receipt` review behaviour (`correct`, `changeProduct`, `confirmDuplicate`, `dismissDuplicate`) validates before it changes anything and records `reviewedAt`; `ReceiptReviewConflict` signals an action that does not fit the state.
- Repository interfaces and their methods have Javadoc: what they store, whether a read locks (`findByIdForUpdate`), and what an absent result means.
- `Receipt` (`domain/receipt/`) is the first structured-data aggregate. Further ones (ROADMAP Phase 3+, for example normalized products) go into new aggregate packages. Keep `Document` the entry point for every upload, and keep media type separate from document type.
- Documentation (see `CLAUDE.md` → Documentation): a new aggregate updates the packages table in `docs/ARCHITECTURE.md`. A new `DocumentType` or a changed job transition or stage updates `docs/INGESTION.md` (classification, processing by document type, progress states, limitations) and, for stages, `docs/EVENT-DELIVERY.md`.
