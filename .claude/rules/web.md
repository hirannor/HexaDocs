---
paths:
  - "src/main/java/**/adapter/web/**"
  - "src/main/resources/static/**"
  - "src/main/resources/templates/**"
---

# REST, WebSocket and frontend

- REST controllers:
  - Package-private, mapped under `/api/<kebab-plural>`.
  - Inject use-case interfaces only.
  - Build commands with `X.issue(XId.from(..), ..)` and map results with `Function` mappers.
  - Return `ResponseEntity`: `201` for create, `202` for upload (async ingestion), `200` for reads.
- Web DTOs belong to the adapter package and never expose domain objects. Requests are JavaBeans. Responses are records or JavaBeans (both exist).
- `DocumentLanguageModel` is duplicated in `gui/workspace` and `rest/document`. Keep the two in sync with `DocumentLanguage`.
- WebSocket (STOMP):
  - The endpoint is `/ws`. Inbound `@MessageMapping` handlers sit under `/app`, for example `/app/chat.ask`.
  - Outbound messages go through an application port implementation (`WebSocketAnswerPublisher`) to `/topic/chat`. Answers are broadcast and must carry `conversationId`.
- Frontend (`static/js`, ES modules, no build step):
  - HTTP calls go only in `api.js` and UI guards in `validation.js`. State and DOM handling live in `workspace.js`, and STOMP code in `chat-client.js`.
  - Render server data with `textContent`, never `innerHTML`.
  - `validation.js` reads `kb.readyDocumentCount`, which `KnowledgeBaseResponse` returns: the number of documents whose ingestion job is COMPLETED, from the `KnowledgeBaseReadiness` use case. The page reads it on load, on Refresh collections, and once when an uploaded document finishes.
  - After an upload the page polls `GET /api/documents/{id}/ingestion` (`DocumentIngestionController`, from `IngestionJobDisplaying.displayByDocumentId`) until the job is COMPLETED or FAILED and shows per-document progress (QUEUED, EXTRACTING, CLASSIFYING, INDEXING, COMPLETED, FAILED). A document without a job yet reads as QUEUED. A running job's state comes from `IngestionJob.currentStage()` in `IngestionJobToStatusResponseMapper`; a new stage needs a state there and an entry in `INGESTION_STEPS` in `workspace.js`, and the state table in `docs/INGESTION.md` ("Upload progress") is updated with it.
- Error handling: one `RestExceptionHandler` (`@RestControllerAdvice` extending `ResponseEntityExceptionHandler`) in `adapter/web/rest`. `ProblemDetail` (RFC 9457) is the only REST error representation; don't add custom error DTOs.
  - Domain `*NotFound` → 404 (add new ones to the handler), `ReceiptReviewConflict` (action does not fit the receipt's state) → 409, `IllegalArgumentException` → 400, Spring MVC exceptions keep their framework status and headers, any other exception → 500 with a generic `detail` (the stack trace is only logged).
  - Domain exceptions carry no HTTP concepts. `UnsupportedDocumentMediaType` → 415 (content-based media type detection on upload). `@Valid` is not used yet.
  - `api.js` reads `detail` from the error body and falls back to `Request failed (<status>)` for empty or non-JSON bodies.
- Receipt review (`/api/receipts`, `ReceiptController` in `adapter/web/rest/receipt`) injects the `ReceiptDisplaying`, `ReceiptCorrecting` and `ReceiptDuplicateResolving` use cases. Its dialog lives in `static/js/receipt-review.js` (a separate ES module because `workspace.js` is large; `workspace.js` only calls `initReceiptReview`), uses `api.js` for every call and renders with `textContent` or input values.
- Uploads accept PDF, JPEG and PNG. `validation.js` (file name and type check) and `workspace.html` (`accept` list) repeat that list, so a new media type changes both along with `DOCUMENT_SUPPORTED_MEDIA_TYPES` and the backend detection.
- Documentation (see `CLAUDE.md` → Documentation): REST endpoints and upload behaviour are described in `docs/INGESTION.md` (upload, progress states), and chat endpoints in `docs/RETRIEVAL-AND-CHAT.md`. A changed path, parameter or state updates them; a changed workflow step updates the README "Typical workflow".
