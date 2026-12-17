---
paths:
  - "src/main/java/**/hexadocs/application/**"
---

# Application layer

- Layout per context: `usecase/` (public use-case interface with Javadoc, plus its command and result records), `port/<concern>/` (outbound port interface with Javadoc, plus DTO records), and `service/` (implementation).
- Services are package-private `@Service` classes with package-private constructors. One service may implement several use cases (`IngestionJobService`). Writes use `@Transactional(propagation = Propagation.REQUIRES_NEW)`.
  - Outlier: `ConversationService` and `ConversationHistoryService` are public. Don't copy that.
- Orchestration between contexts happens in `@EventListener` handlers (`ingestionpipeline/IngestionPipelineEventHandler`, `chat/event/AnswerEventHandler`) that call use-case interfaces. Services don't call other services' implementations.
- Processing by document type: `DocumentProcessingService` (use case `DocumentProcessing`) reads the type from the document and runs exactly one package-private `DocumentProcessingStrategy` per `DocumentType`. Strategies delegate to use-case interfaces of the same context (currently `DocumentVectorIndexing`). A selection failure publishes `DocumentProcessingFailed`.
- Pipeline-stage contract (`DocumentTextExtractionService`, `DocumentClassificationService`, `DocumentProcessingService`, `DocumentVectorIndexingService`):
  - **Late results:** a stage whose result must not be overwritten (classification) rechecks the job under its row lock at the start of the result transaction (`IngestionJobProgressRecording.markDocumentClassified` returns `false` for a finished or already classified job) and discards the result without changes or events.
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
- Application events (`implements ApplicationEvent`) mostly live in `service/`. `DocumentVectorIndexed` in `usecase/` is an outlier. Every event package must be registered in `RabbitMqMessagingConfiguration.messageConverter()`.
- Not-found handling is mixed: the chat and KB services throw domain `XNotFound`, while the document and ingestion services throw `IllegalStateException`. Prefer `XNotFound` where a domain type exists.
- `ChatService` constants `UNKNOWN_ANSWER` and `NO_RELEVANT_INFORMATION` must match the prompt texts in `resources/prompts/chat/`.
- Planned (ROADMAP Phases 3–5, not present yet): structured extraction, analytics and tool-calling use cases go here as new contexts. AI tools and MCP adapters must call these use cases rather than repositories.
