---
name: add-pipeline-event
description: Add or extend an event-driven pipeline stage in HexaDocs (ingestion, document classification, structured extraction) — new event records, RabbitMQ registration, stage service with failure events, and listener wiring. Use when a new processing step must run asynchronously between existing ingestion stages or after them.
---

# Add an event-driven pipeline stage

Current chain (`application/ingestionpipeline/IngestionPipelineEventHandler.java`):
`DocumentRegistered → IngestionJobStarted → DocumentTextExtracted | DocumentTextExtractionFailed → DocumentVectorIndexed | DocumentVectorIndexingFailed → job COMPLETED / FAILED`.

These steps are the current default. If one doesn't fit, deviate deliberately and say why. Keep the dependency direction, the port boundaries and the failure-event contract.

1. **Events.**
   - Success shape: `record XDone(MessageId id, IngestionJobId ingestionJobId, DocumentId …, KnowledgeBaseId …) implements ApplicationEvent` with `static record(..)`.
   - Failure shape: `record XFailed(MessageId id, IngestionJobId ingestionJobId, String error)`.
   - Put application events in `application/<ctx>/service/`. Use `DomainEvent` only when an aggregate raises the event through `addEvent`.
2. **Register for RabbitMQ.**
   - Add each new event's package to `RabbitMqMessagingConfiguration.messageConverter()`. Otherwise the listener can't deserialize it and the message is rejected after retries.
   - Add each new ingestion event class to `RabbitMqMessagePublisher.OUTBOX_ROUTED`. That way it goes through the transactional outbox: stored through `OutboxRepository` with the producing transaction, then relayed with publisher confirms instead of being sent directly. Delivery is at-least-once, so the consumer must be idempotent. Only non-ingestion events (knowledge base, chat) stay out of the set.
3. **Command and use case.** Add `record DoX(CommandId id, IngestionJobId ingestionJobId, …) implements Command` with `issue(..)`, and a use-case interface (nominalized name, Javadoc) in `usecase/`.
4. **Stage service.**
   - Package-private `@Service` that loads its inputs through ports and publishes `XDone` via `MessagePublisher`.
   - Run slow work (OCR, parsing, LLM or embedding calls) outside any database transaction. Write the stage's result and publish `XDone` in one short transaction, so both commit or roll back together (see `DocumentTextExtractionService`). Publish `XFailed` only after that transaction has rolled back.
   - **Failure-event contract (unchanged):** a stage failure never escapes. It always becomes `XFailed.record(jobId, message)`.
   - **Catch once, at the stage boundary** (the use-case method body), with `catch (Exception)`. Never catch `Throwable` or `Error`. Don't add inner catch blocks in helpers or adapters just to swallow errors. Let them throw specific exceptions instead of returning null or empty values, so the job's `ERROR` says what went wrong.
   - **In the catch block:**
     - Log `"… failed | ingestionJobId={} | documentId={}"` with the exception itself, so the stack trace is kept.
     - On `InterruptedException`, restore the interrupt flag.
     - Publish `XFailed` with `e.getMessage()`, or the exception's class name when the message is null.
5. **Wire the listeners** in `IngestionPipelineEventHandler` (or a new handler in the same style):
   - re-point the previous stage's success event to the new command;
   - send `XDone` on to the next stage;
   - send `XFailed` to `IngestionJobFailing.fail(FailIngestionJob.issue(..))`.
   - Every path must end in `IngestionJobCompleting` or `IngestionJobFailing`.
6. **Branching by type** (ROADMAP: media type → extraction, document type → processing):
   - Branch inside the handler or stage on a domain value.
   - The existing PDF → extract → chunk → index path must keep working unchanged.
7. **Verify.**
   - `./mvnw verify`.
   - A stage inside the ingestion chain always meets the full-regression criterion, because job completion depends on it. Start the stack and upload `docs/hexadocs_rag_test.pdf`. The job in `HEX_INGESTION_JOBS` must reach `COMPLETED`. Then run R01–R07 from `docs/RAG-EVALUATION.md`.
   - Exercise the failure path once, for example with an invalid input. The job must reach `FAILED` with a meaningful `ERROR`.
   - For a new document or media type, also upload representative samples of that type and confirm COMPLETED, or FAILED with a meaningful `ERROR`.
   - Inspect state with read-only SQL (IntelliJ database tools). Don't read `logs/` or `storage/`.
