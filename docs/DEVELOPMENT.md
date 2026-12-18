# 🛠️ HexaDocs — Development

How to build and test HexaDocs, run it from the IDE against the Compose infrastructure, set up Tesseract on the host, the schema policy before the first release, and where to document a change.

[← Back to the README](../README.md)

## Contents

- [Build and tests](#build-and-tests)
- [Continuous integration](#continuous-integration)
- [Running from the IDE](#running-from-the-ide)
- [Tesseract OCR on the host](#tesseract-ocr-on-the-host)
- [OCR preprocessing evaluation](#ocr-preprocessing-evaluation)
- [Schema changes before the first release](#schema-changes-before-the-first-release)
- [Where to document a change](#where-to-document-a-change)

Project conventions for code (architecture rules, naming, wiring) are in [`CLAUDE.md`](../CLAUDE.md) and `.claude/rules/`.

## Build and tests

Requires JDK 25. The Maven wrapper downloads Maven.

```bash
./mvnw verify        # Windows: mvnw.cmd verify
```

`verify` compiles, runs all tests and packages the Spring Boot jar. The tests are plain JUnit 5 unit tests (AssertJ, Mockito) without a Spring context or database, so no infrastructure is needed. `ApplicationLayerArchitectureTest` enforces the application-layer dependency rules ([Architecture](ARCHITECTURE.md#principles)).

Ingestion, retrieval and answer changes are additionally checked manually with the [RAG evaluation](RAG-EVALUATION.md) against a running stack.

## Continuous integration

GitHub Actions (`.github/workflows/ci.yaml`) runs on every push to `main` and every pull request against `main`: Ubuntu, Temurin JDK 25 with the Maven cache, then `mvn --batch-mode --update-snapshots verify`.

## Running from the IDE

1. Start only the infrastructure:
   ```bash
   docker compose up -d postgres rabbitmq ollama ollama-init
   ```
   `ollama-init` pulls the Ollama models named in `.env`.
2. Install Tesseract and its language data on the host and set `TESSDATA_PREFIX` ([below](#tesseract-ocr-on-the-host)).
3. Run `io.github.hirannor.hexadocs.HexaDocsApplication` with the `.env` values as environment variables of the run configuration. Spring Boot does not read `.env` itself. Keep `POSTGRES_HOST=localhost`, `POSTGRES_PORT=5342`, `RABBITMQ_HOST=localhost` and `OLLAMA_BASE_URL=http://localhost:11434`.
4. Open <http://localhost:8080>.

All differences between an IDE run and the Compose `app` container (hosts, ports, storage and log paths, Liquibase contexts) are listed in [Configuration](CONFIGURATION.md#local-run-vs-docker-compose).

## Tesseract OCR on the host

The Docker image contains Tesseract and the `eng` and `hun` language data. For an IDE run, install them on the host.

**Windows:** use the installer from <https://github.com/UB-Mannheim/tesseract/wiki>.

**Linux:**

```bash
sudo apt install tesseract-ocr
```

**macOS:**

```bash
brew install tesseract
```

**Language data.** Tesseract needs trained data for every language in `TESSERACT_LANGUAGE` (default `eng+hun`). Hungarian data is available from <https://github.com/tesseract-ocr/tessdata_best/blob/main/hun.traineddata>, or on Ubuntu:

```bash
sudo apt install tesseract-ocr-hun
```

**`TESSDATA_PREFIX`** must point to the directory that contains the `.traineddata` files. The OCR adapter reads the environment variable first and otherwise uses `${user.home}/tessdata`. Windows PowerShell example:

```powershell
$env:TESSDATA_PREFIX = "C:\Program Files\Tesseract-OCR\tessdata"
```

**Native library versions.** On Windows, Tess4J uses its bundled Tesseract and Leptonica DLLs. On Linux and macOS it loads the system libraries, and Tess4J 5.22 needs Tesseract 5.5 and a recent Leptonica: with an older Leptonica (for example 1.82 on Ubuntu 24.04), every OCR call fails with `UnsatisfiedLinkError` (`pixFindBaselinesGen`). The Docker runtime image is therefore based on Ubuntu 26.04 (Tesseract 5.5.0, Leptonica 1.86.0). Keep the base image and the Tess4J version in step.

## OCR preprocessing evaluation

An opt-in test measures OCR quality with and without [image preprocessing](INGESTION.md#image-preprocessing). It is skipped by `verify` and CI and needs Tesseract language data in `TESSDATA_PREFIX`:

```bash
./mvnw test -Dtest=OcrPreprocessingEvaluationTest -Dhexadocs.ocr-evaluation=true
# optional: -Dhexadocs.ocr-evaluation.language=eng+hun
```

Method, results and pass criteria: [OCR Preprocessing](OCR-PREPROCESSING.md#rerunning-the-measurement).

## Schema changes before the first release

HexaDocs is not released yet, so the Liquibase changesets (`src/main/resources/adapter/persistence/ddl/1.0.0/`) describe the current schema rather than its history. A change to an existing table goes into that table's original changeset, and a new table gets a new changeset. No backfills or compatibility steps are kept for older schemas.

A local database created by an older build then fails at startup with a Liquibase checksum validation error. Recreate it, or apply the changed DDL by hand and clear the checksum of exactly the edited changeset (`UPDATE DATABASECHANGELOG SET MD5SUM = NULL WHERE ID = … AND AUTHOR = … AND FILENAME = …`) in one transaction. Never bypass the check.

Once HexaDocs is released, applied changesets become immutable and schema changes are added as new changesets.

## Where to document a change

Documentation is updated in the same commit or pull request as the implementation, for features, bug fixes, refactorings and configuration changes alike. Update only what the change made stale; when nothing is affected, say "No documentation changes needed" in the pull request. Each fact has one owning document; the others link to it. The same map, with the update triggers, is in [`CLAUDE.md`](../CLAUDE.md) → Documentation.

| Change | Document to update |
|---|---|
| New or changed capability, phase status or quick start | [README](../README.md) (features, status table, quick start) and, for roadmap items, [Roadmap](ROADMAP.md) |
| New or changed setting or default | `application.yaml` or code, `.env.example`, and [Configuration](CONFIGURATION.md), including default and local-vs-Compose differences |
| New event, `OUTBOX_ROUTED` change or new stage | [Ingestion](INGESTION.md) (pipeline, progress states) and [Event Delivery](EVENT-DELIVERY.md) (routing, transaction boundaries, recovery stages) |
| New adapter or port | Component diagram and table in [Architecture](ARCHITECTURE.md), selector in [Configuration](CONFIGURATION.md#adapter-selectors) |
| Retrieval, rewriting or answer behaviour | [Retrieval and Chat](RETRIEVAL-AND-CHAT.md) |
| Compose service, volume or Dockerfile change | [Deployment](DEPLOYMENT.md) |
| Build, tests, CI or local setup | This document |
| Bug fix that changes documented behaviour or resolves a documented limitation or defect | The owning section and its "Limitations", the README limitations summary; remove the fixed issue's reference |
| Rename, move or removal of a documented class, setting, event, table or endpoint | Every document that names it, including diagrams |
| Regression prompts or expected answers | [RAG Evaluation](RAG-EVALUATION.md) |
| OCR preprocessing measurement | [OCR Preprocessing](OCR-PREPROCESSING.md) |
