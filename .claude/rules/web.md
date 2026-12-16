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
  - `validation.js` reads `kb.readyDocumentCount`, which `KnowledgeBaseResponse` returns: the number of documents whose ingestion job is COMPLETED, from the `KnowledgeBaseReadiness` use case. The page reads it on load and on Refresh collections; it is not live.
- Error handling: one `RestExceptionHandler` (`@RestControllerAdvice` extending `ResponseEntityExceptionHandler`) in `adapter/web/rest`. `ProblemDetail` (RFC 9457) is the only REST error representation; don't add custom error DTOs.
  - Domain `*NotFound` → 404 (add new ones to the handler), `IllegalArgumentException` → 400, Spring MVC exceptions keep their framework status and headers, any other exception → 500 with a generic `detail` (the stack trace is only logged).
  - Domain exceptions carry no HTTP concepts. A dedicated 415 mapping is deferred to the multi-format upload issue (#7). `@Valid` is not used yet.
  - `api.js` reads `detail` from the error body and falls back to `Request failed (<status>)` for empty or non-JSON bodies.
- Planned (ROADMAP Phase 1): uploads become multi-format. The PDF-only checks here and in `validation.js` and `workspace.html` will need to change along with the backend MIME detection.
