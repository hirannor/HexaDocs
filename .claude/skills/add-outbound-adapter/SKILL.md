---
name: add-outbound-adapter
description: Add a new outbound port and its adapter in HexaDocs (e.g. a new text extractor, document classifier, storage backend or AI capability), wired through an explicit adapter configuration. Use when introducing a new external technology or an alternative implementation of an existing port.
---

# Add an outbound port + adapter

Reference implementations: `adapter/classification/` (smallest) and `adapter/ocr/tesseract/` (with properties and a bean, implementing a shared `infrastructure` interface).

These steps are the current default. If one doesn't fit, deviate deliberately and say why. Keep the dependency direction and the port boundaries.

1. **Port: reuse first.**
   - **Reuse an existing port** when its contract fits: the same inputs and outputs, the same meaning, and the same failure behaviour. The new adapter is then just another implementation.
   - **Don't widen an existing port** to fit one adapter.
   - **Add a new port only when justified**, for example when fitting the existing one would need framework types, unrelated parameters, or a change of meaning that affects current callers. State the reason in the summary or PR.
   - **A new port** is a public interface with Javadoc in `application/<ctx>/port/<concern>/`. Use only domain or application types in its signature (records for DTOs), with no framework types.
   - **A port is for an external technology, not for reaching another part of the application.** Don't add a port whose adapter only forwards to a use case or to a domain repository: a service uses the domain repository (`IngestionJobRepository`) or the existing port (`DocumentTextStorage`) directly, and never calls a use case (see `.claude/rules/application.md`).
   - **Shared technical concern used between adapters** (not a business capability): put the interface in `infrastructure/<concern>/` instead. For example, the RabbitMQ adapter stores outbox messages through `infrastructure/messaging/outbox/OutboxRepository`, which the JPA adapter implements.
2. **Adapter.** Create `adapter/<kind>/<impl>/<Impl><PortName>.java` as a package-private `@Component` with a package-private constructor and constructor injection. Framework types stay inside this package. An adapter never imports another adapter's classes. When it needs something another adapter provides, inject an interface from `application` or `infrastructure`.
3. **Configuration.** Create `<Impl>Configuration` in the same package:
   `@Configuration @ComponentScan @ConditionalOnProperty(value = "adapter.<kind>", havingValue = "<impl>")`.
   Add `@EnableConfigurationProperties(<Impl>Properties.class)` if the adapter has settings. Properties classes are records, validated in the compact constructor; JavaBeans also exist in the codebase.
4. **Register.** Add the configuration to `@Import` in `HexaDocsApplication`. The root component scan excludes `adapter..*`, so without this the bean is never created.
5. **Configure.**
   - Add the selector under `adapter:` in `application.yaml` and its settings with `${ENV_VAR:default}`.
   - Document new env vars in `.env.example` and in `docs/CONFIGURATION.md` (settings table, default source, any default or local-vs-Compose difference), and the selector in its "Adapter selectors" table.
   - Pass them through `docker-compose.yaml` `app.environment` only if a container-specific value is needed.
   - Ask before changing runtime configuration if the user hasn't requested it.
   - Add the adapter (and a new port) to the component diagram and table in `docs/ARCHITECTURE.md`, in the existing `classDef` palette.
6. **Several implementations of one port:** introduce a selecting strategy in the application layer or a composite adapter. Text extractors already have one: a new `TextExtractor` declares its media types in `mediaTypes()`, and `TextExtractorSelection` picks it up. OCR goes through `OcrEngine`. Leave existing behaviour (`HybridPdfTextExtractor` for PDF) unchanged.
7. **Verify.**
   - `./mvnw verify` must pass.
   - Start the app and check the bean is active (startup log).
   - **On the ingestion, retrieval or answer path** (extraction, chunking, embeddings, vector or BM25 search, classification, rewriting, prompts): run the full R01–R07 regression in `docs/RAG-EVALUATION.md`, plus representative samples of any new document or media type.
   - **Otherwise** (for example file storage, messaging or a non-RAG integration): do targeted checks that the port behaves as expected through its use case. See `CLAUDE.md` → Verification.
   - **Documentation check** (`CLAUDE.md` → Verification): the diagram, the configuration tables and any behaviour the adapter changes (for example in `docs/INGESTION.md` or `docs/RETRIEVAL-AND-CHAT.md`) match the implementation. Report the documents updated.
