---
paths:
  - "src/main/java/**/hexadocs/application/**"
---

# Application layer

- Layout per context: `usecase/` (public use-case interface with Javadoc, plus its command and result records), `port/<concern>/` (outbound port interface with Javadoc, plus DTO records), and `service/` (implementation).
  - A context with many services groups `service/` into subpackages by pipeline stage. `document/service/` has `upload/`, `extraction/`, `classification/`, `processing/` and `indexing/`; shared helpers such as `FailureMessages` stay in `service/`. Each stage's events live with its service. A new event subpackage must be registered in the message converter (see below).
- Services are package-private `@Service` classes with package-private constructors. One service may implement several use cases (`IngestionJobService`). Writes use `@Transactional(propagation = Propagation.REQUIRES_NEW)`.
  - Outlier: `ConversationService` and `ConversationHistoryService` are public. Don't copy that.
- **Use cases are entry points, not internal contracts.** Only inbound adapters (REST, WebSocket, GUI, Rabbit listener), `@EventListener` handlers (`ingestionpipeline/IngestionPipelineEventHandler`, `chat/event/AnswerEventHandler`, `receipt/event/ReceiptIngestionEventHandler`) and triggers (`StalledIngestionJobRecoveryScheduler`) call use cases.
- **An application service never depends on a use case or on another application service**, of its own context or another one. This also applies to processing strategies and other classes in `service/`. `ApplicationLayerArchitectureTest` enforces it; its only exception is the scheduler.
  - Use instead: domain repositories (`IngestionJobRepository`), the aggregate's own behaviour, outbound ports (`port/<concern>/`, also another context's existing port such as `DocumentTextStorage`), and `infrastructure` abstractions (`MessagePublisher`).
  - **Changing an ingestion job from a stage service:** in the stage's result transaction, `ingestionJobs.findByIdForUpdate(id)`, call the domain transition (`markTextExtracted()`, `markDocumentClassified()`, `markStructuredDataStored()` return `false` when the job is finished or the progress is already recorded), and `save` only when it returns `true`. The invariants stay in `IngestionJob`.
  - **Reusable application logic** goes into a focused internal component in the owning context, used directly by the services and by the use case's own implementation. Example: `document/service/indexing/DocumentVectorIndexer` (`@Component`) runs the indexing stage; `GeneralDocumentProcessingStrategy` uses it, and `DocumentVectorIndexingService` exposes it as the `DocumentVectorIndexing` use case for event handlers.
  - Don't turn a use case into a port: a port that only forwards to another context's use case or repository is the same dependency under another name. Don't add facades or coordinators for this.
  - **Handing work to another context** is an event that the other context's handler turns into a call to its own use case (`ReceiptDocumentProcessingStrategy` publishes `ReceiptProcessingRequested`).
- Processing by document type: `DocumentProcessingService` (use case `DocumentProcessing`) reads the type from the document and runs exactly one package-private `DocumentProcessingStrategy` per `DocumentType`. Strategies use internal components of the same context (`GeneralDocumentProcessingStrategy` → `DocumentVectorIndexer`), never a use case, or hand over to another context by event (`ReceiptDocumentProcessingStrategy` publishes `ReceiptProcessingRequested`). A selection failure publishes `DocumentProcessingFailed`.
- Pipeline-stage contract (`DocumentTextExtractionService`, `DocumentClassificationService`, `DocumentProcessingService`, `DocumentVectorIndexer`, `ReceiptExtractionService`):
  - **Late results:** a stage whose result must not be overwritten (classification, receipt extraction) locks the job at the start of the result transaction and applies its result only if the job's transition returns `true` (not finished, progress not yet recorded). Otherwise it discards the result without changes or events.
  - **Finished jobs:** a stage that can skip expensive work for a recorded result (receipt extraction) first reads the job. For a finished job it does nothing and publishes nothing.
  - **Contract:** a stage failure never escapes. The stage publishes `XFailed.record(ingestionJobId, message)`, and a handler turns every `*Failed` event into `IngestionJobFailing.fail(..)`.
  - **Where to catch:** once, at the stage boundary (the use-case method body). Catch `Exception`, never `Throwable` or `Error`. Don't add catch blocks deeper in helpers or adapters just to swallow errors. Let them throw specific exceptions instead of returning null or empty values.
  - **On catch:**
    - Log the exception itself (stack trace) together with `ingestionJobId` and `documentId`.
    - On `InterruptedException`, restore the interrupt flag.
    - Publish a meaningful message: `e.getMessage()`, or the exception's class name when that is null.
- Stall recovery (`ingestionpipeline/service/StalledIngestionJobRecoveryService`, triggered by `StalledIngestionJobRecoveryScheduler`):
  - It is a use case (`StalledIngestionJobRecovering`) that works against `IngestionJobRepository` and `MessagePublisher` only.
  - It claims stalled jobs with row locks and, in the same transaction, counts the attempt and publishes the current stage's existing input event through the outbox (`TEXT_EXTRACTION` → `IngestionJobStarted`, `DOCUMENT_CLASSIFICATION` → `DocumentTextExtracted`, `VECTOR_INDEXING` → `DocumentClassified`). After `INGESTION_RECOVERY_MAX_ATTEMPTS` it fails the job.
  - It fails jobs through the domain `fail(..)` transition, because `IngestionJobFailing` runs `REQUIRES_NEW` and would wait for the lock recovery already holds.
  - Job state changes elsewhere load the job with `findByIdForUpdate`.
  - Recovery adds no new event types. A stage it re-drives must tolerate duplicate and late input events.
- Application events (`implements ApplicationEvent`) mostly live in `service/` (or its stage subpackage). `DocumentVectorIndexed` in `usecase/` is an outlier. Every event package must be registered in `RabbitMqMessagingConfiguration.messageConverter()`. Moving an event class changes its type name in messages: messages still queued or in the outbox under the old name are then rejected as untrusted and dead-lettered, so let running ingestion finish before deploying such a move, and name it as a merge risk in the PR.
- Receipt review (`receipt/service/ReceiptReviewService`, use cases `ReceiptDisplaying`, `ReceiptCorrecting`, `ReceiptDuplicateResolving`) is not a pipeline stage: it loads the receipt with `findByIdForUpdate`, applies one aggregate behaviour and `update`s it in one `REQUIRES_NEW` transaction, publishes nothing and does not touch the ingestion job. It reuses `ReceiptProductResolver.findStored` for stored mappings and writes mappings through `ProductMappingRepository.saveOrReplace`.
- Not-found handling is mixed: the chat and KB services throw domain `XNotFound`, while the document and ingestion services throw `IllegalStateException`. Prefer `XNotFound` where a domain type exists.
- `ChatService` constants `UNKNOWN_ANSWER` and `NO_RELEVANT_INFORMATION` must match the prompt texts in `resources/prompts/chat/`.
- Structured extraction exists as its own context (`application/receipt/`). Planned (ROADMAP Phases 4–5, not present yet): analytics and tool-calling use cases go here as new contexts. AI tools and MCP adapters must call these use cases rather than repositories.
- Documentation (see `CLAUDE.md` → Documentation): a changed stage, event, transaction boundary or recovery stage updates `docs/INGESTION.md` and `docs/EVENT-DELIVERY.md`. A changed chat flow updates `docs/RETRIEVAL-AND-CHAT.md`.
