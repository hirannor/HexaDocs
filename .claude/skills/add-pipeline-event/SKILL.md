---
name: add-pipeline-event
description: Add or extend an event-driven pipeline stage in HexaDocs (ingestion, document classification, structured extraction) — new event records, RabbitMQ registration, stage service with failure events, and listener wiring. Use when a new processing step must run asynchronously between existing ingestion stages or after them.
---

# Add an event-driven pipeline stage

Current chain (`application/ingestionpipeline/IngestionPipelineEventHandler.java`):
`DocumentRegistered → IngestionJobStarted → DocumentTextExtracted | DocumentTextExtractionFailed → DocumentClassified | DocumentClassificationFailed → DocumentProcessing (strategy by DocumentType) | DocumentProcessingFailed → [RECEIPT: ReceiptProcessingRequested → ReceiptExtracted | ReceiptExtractionFailed, in `receipt/event/ReceiptIngestionEventHandler`] → DocumentVectorIndexed | DocumentVectorIndexingFailed → job COMPLETED / FAILED`.

Document classification (`DocumentClassificationService`) is the reference for a stage with an LLM call and its own progress flag (`IngestionJob.documentClassified`, `IngestionStage.DOCUMENT_CLASSIFICATION`). Receipt extraction (`ReceiptExtractionService`) is the most recent one: a stage in its own context, reached by event from a processing strategy, with a progress flag (`structuredDataStored`) but no recovery stage of its own.

These steps are the current default. If one doesn't fit, deviate deliberately and say why. Keep the dependency direction, the port boundaries and the failure-event contract.

1. **Events.**
   - Success shape: `record XDone(MessageId id, IngestionJobId ingestionJobId, DocumentId …, KnowledgeBaseId …) implements ApplicationEvent` with `static record(..)`.
   - Failure shape: `record XFailed(MessageId id, IngestionJobId ingestionJobId, String error)`.
   - Put application events with their stage service, in `application/<ctx>/service/` or its stage subpackage (`document/service/classification/`). Use `DomainEvent` only when an aggregate raises the event through `addEvent`.
2. **Register for RabbitMQ.**
   - Add each new event's package to `RabbitMqMessagingConfiguration.messageConverter()`. Otherwise the listener can't deserialize it: the message is a poison message and is dead-lettered to `messages.dlq` at once, without retries.
   - Add each new ingestion event class to `RabbitMqMessagePublisher.OUTBOX_ROUTED`. That way it goes through the transactional outbox: stored through `OutboxRepository` with the producing transaction, then relayed with publisher confirms instead of being sent directly. Delivery is at-least-once, so the consumer must be idempotent. Only non-ingestion events (knowledge base, chat) stay out of the set.
3. **Command and use case.** Add `record DoX(CommandId id, IngestionJobId ingestionJobId, …) implements Command` with `issue(..)`, and a use-case interface (nominalized name, Javadoc) in `usecase/`.
4. **Stage service.**
   - Package-private `@Service` that loads its inputs through ports and publishes `XDone` via `MessagePublisher`.
   - Run slow work (OCR, parsing, LLM or embedding calls) outside any database transaction. Write the stage's result and publish `XDone` in one short transaction, so both commit or roll back together (see `DocumentTextExtractionService`). Publish `XFailed` only after that transaction has rolled back.
   - **No use cases inside the service.** A stage service (and a processing strategy) never depends on a use-case interface or another `@Service`, of any context. It uses domain repositories, aggregate behaviour, outbound ports, `infrastructure` abstractions and, for shared stage logic, a focused internal component (`DocumentVectorIndexer`). Use cases are only called from event handlers and inbound adapters. `ApplicationLayerArchitectureTest` fails the build otherwise. Don't wrap a foreign use case or repository in a new port to get around this.
   - **Job progress:** record it in the result transaction directly on the aggregate: `ingestionJobs.findByIdForUpdate(id)`, then the job's `markX()` transition, then `ingestionJobs.save(job)` when it returns `true`. Add the progress flag and its transition to `IngestionJob` (idempotent, no-op for a finished job, returns whether it recorded the progress now).
   - If a late or duplicate run must not overwrite a committed result, apply the result only when that transition returns `true` (the job is not finished and the progress was not set yet). Otherwise discard the result without changes or events (see `DocumentClassificationService` and `ReceiptExtractionService`).
   - If the stage can skip its expensive work for an already recorded result (re-drive, redelivery), read the job first: do nothing for a finished job, and re-publish the success event only for a running job with recorded progress (see `ReceiptExtractionService`).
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
   - **Idempotency (#32):** every event may arrive more than once, and may arrive late: redelivery, outbox at-least-once, a manual DLQ replay or a recovery re-drive. Each handler skips events for a finished job (`isSkipped(.., IngestionJob::isFinished)`). A stage whose success is recorded on the job (like `textExtracted`) also skips its input event, and ignores its own failure event, once that progress is set. A repeated run must produce the same result (deterministic ids, replace instead of append).
6. **Dead-letter and recovery compatibility.**
   - **Dead-lettering:** a handler exception that escapes (anything but the stage service's own `XFailed` path) is retried by the listener (`messaging.rabbit.retry.max-attempts`). Then `DeadLetteringMessageRecoverer` rejects the message, and the broker moves it to `messages.dlq` with its headers. Its job stalls until stall recovery re-drives it. Don't swallow exceptions to avoid dead-lettering, and don't requeue in a loop.
   - **Progress:** a stage's success must change the job, with `updatedAt` set by the domain transition, in the same transaction as the stage's success event. Otherwise stall recovery sees no progress and re-drives the stage, or fails the job, while it is healthy.
   - **Stage for recovery:** if the new stage gets its own progress flag, extend `IngestionStage`, `IngestionJob.currentStage()` and the re-drive `switch` in `StalledIngestionJobRecoveryService`. The re-drive publishes the stage's existing input event again, built from the job alone, so keep stage events free of data the job doesn't hold (`DocumentClassified` carries no document type for this reason). The stage after it is then re-driven with the new stage's success event (`VECTOR_INDEXING` → `DocumentClassified`). Add no new recovery events.
   - **New progress columns** go into the table's original changeset (pre-release policy), initialized by the domain without a database default. Existing local databases need the approved reconciliation, recorded in `docs/DEVELOPMENT.md` ("Schema changes before the first release").
   - **Locking:** job state changes load the job with `IngestionJobRepository.findByIdForUpdate` (row lock), never with `findById`, so a concurrent recovery (which claims with `FOR UPDATE SKIP LOCKED`) cannot be overwritten and terminal states stay terminal.
   - **Duration:** a stage that can run longer than `INGESTION_STALL_THRESHOLD`, including its time waiting in the queue, gets re-driven while healthy. That repeats the expensive work, and after `INGESTION_RECOVERY_MAX_ATTEMPTS` re-drives the job is failed prematurely. Document the expected duration, and raise the threshold if needed.
7. **Branching by type** (ROADMAP: media type → extraction, document type → processing):
   - Branch inside the handler or stage on a domain value.
   - Document type already branches this way: `DocumentProcessingService` selects one `DocumentProcessingStrategy` per `DocumentType` (startup fails if a type has none or two). Type-specific processing goes into that type's strategy (for receipts, `ReceiptDocumentProcessingStrategy`), not into `IngestionPipelineEventHandler`.
   - The existing PDF → extract → chunk → index path must keep working unchanged.
8. **Document** (same change, see `CLAUDE.md` → Documentation):
   - `docs/INGESTION.md`: the pipeline workflow and event chain, and the progress-state table if the UI shows a new state.
   - `docs/EVENT-DELIVERY.md`: the routing table (must list exactly the classes in `OUTBOX_ROUTED`), the transaction-boundaries table, and the recovery stage table if `IngestionStage` changes.
   - New settings in `docs/CONFIGURATION.md`; a moved event package in `docs/DEVELOPMENT.md`.
   - The stage's limitations (duration, failure modes) in the owning document's "Limitations", and the README features or status table if the stage adds a capability.
   - Commit the documentation with the stage, and run the documentation check from `CLAUDE.md` → Verification in step 9.
9. **Verify.**
   - `./mvnw verify`.
   - A stage inside the ingestion chain always meets the full-regression criterion, because job completion depends on it. Start the stack and upload `samples/hexadocs_rag_test.pdf`. The job in `HEX_INGESTION_JOBS` must reach `COMPLETED`. Then run R01–R07 from `docs/RAG-EVALUATION.md`.
   - Exercise the failure path once, for example with an invalid input. The job must reach `FAILED` with a meaningful `ERROR`.
   - For a new document or media type, also upload representative samples of that type and confirm COMPLETED, or FAILED with a meaningful `ERROR`.
   - Inspect state with read-only SQL (IntelliJ database tools). Don't read `logs/` or `storage/`.
