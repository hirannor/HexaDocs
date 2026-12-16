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
  - `validation.js` reads `kb.readyDocumentCount`, which the API doesn't return yet.
- Error handling and validation don't exist: there is no `@RestControllerAdvice` and no `@Valid`, so errors become HTTP 500. Add them only when asked. In that case, use one advice in `adapter/web/rest` that maps `*NotFound` to 404 and `IllegalArgumentException` to 400.
- Planned (ROADMAP Phase 1): uploads become multi-format. The PDF-only checks here and in `validation.js` and `workspace.html` will need to change along with the backend MIME detection.
