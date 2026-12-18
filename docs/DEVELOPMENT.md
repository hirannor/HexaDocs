# 🛠️ HexaDocs — Development

How to build and test HexaDocs, run it from the IDE against the Compose infrastructure, set up Tesseract on the host, reconcile a local database after a schema change, and where to document a change.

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

HexaDocs is not released yet, so the Liquibase changesets (`src/main/resources/adapter/persistence/ddl/1.0.0/`) describe the current schema rather than its history. A change to an existing table is made in that table's original changeset. A database created by an older build then fails at startup with a Liquibase checksum validation error. Never bypass that check. Reconcile the database explicitly instead, or recreate it, which deletes all data. Every approved reconciliation is recorded here.

**Stalled job recovery** added `UPDATED_AT`, `RECOVERY_ATTEMPTS` and an index to `HEX_INGESTION_JOBS` in `003-create-ingestion-jobs.xml`. An existing database is reconciled without data loss in one transaction:

```sql
BEGIN;
ALTER TABLE HEX_INGESTION_JOBS ADD COLUMN UPDATED_AT TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP;
ALTER TABLE HEX_INGESTION_JOBS ALTER COLUMN UPDATED_AT DROP DEFAULT;
ALTER TABLE HEX_INGESTION_JOBS ADD COLUMN RECOVERY_ATTEMPTS INTEGER NOT NULL DEFAULT 0;
ALTER TABLE HEX_INGESTION_JOBS ALTER COLUMN RECOVERY_ATTEMPTS DROP DEFAULT;
CREATE INDEX IDX_JOB_STATUS_UPDATED_AT ON HEX_INGESTION_JOBS (STATUS, UPDATED_AT);
-- Liquibase recalculates and stores the checksum of exactly this changeset on the next start.
UPDATE DATABASECHANGELOG SET MD5SUM = NULL
WHERE ID = '003-create-ingestion-jobs' AND AUTHOR = 'hirannor'
  AND FILENAME = 'adapter/persistence/ddl/1.0.0/003-create-ingestion-jobs.xml';
COMMIT;
```

**Document classification** added `DOCUMENT_TYPE` to `HEX_DOCUMENTS` (`001-create-documents.xml`) and `DOCUMENT_CLASSIFIED` to `HEX_INGESTION_JOBS` (`003-create-ingestion-jobs.xml`). Both columns are set by the domain and have no database default. The temporary defaults below only fill existing rows: existing documents become `GENERAL`, and existing jobs keep their status.

```sql
BEGIN;
ALTER TABLE HEX_DOCUMENTS ADD COLUMN DOCUMENT_TYPE VARCHAR(32) NOT NULL DEFAULT 'GENERAL';
ALTER TABLE HEX_DOCUMENTS ALTER COLUMN DOCUMENT_TYPE DROP DEFAULT;
ALTER TABLE HEX_INGESTION_JOBS ADD COLUMN DOCUMENT_CLASSIFIED BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE HEX_INGESTION_JOBS ALTER COLUMN DOCUMENT_CLASSIFIED DROP DEFAULT;
UPDATE DATABASECHANGELOG SET MD5SUM = NULL
WHERE AUTHOR = 'hirannor'
  AND ((ID = '001-create-documents' AND FILENAME = 'adapter/persistence/ddl/1.0.0/001-create-documents.xml')
    OR (ID = '003-create-ingestion-jobs' AND FILENAME = 'adapter/persistence/ddl/1.0.0/003-create-ingestion-jobs.xml'));
COMMIT;
```

An unfinished job whose text was already extracted is then re-driven through classification by stall recovery.

**Structured receipt extraction** added `STRUCTURED_DATA_STORED` to `HEX_INGESTION_JOBS` (`003-create-ingestion-jobs.xml`) and new tables (`011-create-receipts.xml`, created by Liquibase on the next start). Existing jobs have no stored structured data:

```sql
BEGIN;
ALTER TABLE HEX_INGESTION_JOBS ADD COLUMN STRUCTURED_DATA_STORED BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE HEX_INGESTION_JOBS ALTER COLUMN STRUCTURED_DATA_STORED DROP DEFAULT;
UPDATE DATABASECHANGELOG SET MD5SUM = NULL
WHERE ID = '003-create-ingestion-jobs' AND AUTHOR = 'hirannor'
  AND FILENAME = 'adapter/persistence/ddl/1.0.0/003-create-ingestion-jobs.xml';
COMMIT;
```

**Receipt validation** added `VALIDATION_STATUS` to `HEX_RECEIPTS` (`011-create-receipts.xml`) and a new table (`012-create-receipt-validation-findings.xml`, created by Liquibase on the next start). A database that already ran `011` needs the column. Receipts stored earlier were never validated, so they become `PENDING`. That records the absence of validation, not a detected inconsistency, and it is not `NEEDS_REVIEW`, which always has at least one finding. Nothing re-validates them yet, so they stay `PENDING`:

```sql
BEGIN;
ALTER TABLE HEX_RECEIPTS ADD COLUMN VALIDATION_STATUS VARCHAR(16) NOT NULL DEFAULT 'PENDING';
ALTER TABLE HEX_RECEIPTS ALTER COLUMN VALIDATION_STATUS DROP DEFAULT;
UPDATE DATABASECHANGELOG SET MD5SUM = NULL
WHERE ID = '011-create-receipts' AND AUTHOR = 'hirannor'
  AND FILENAME = 'adapter/persistence/ddl/1.0.0/011-create-receipts.xml';
COMMIT;
```

**Receipt duplicate detection** added `CONTENT_FINGERPRINT`, `DUPLICATE_STATUS`, `DUPLICATE_OF_RECEIPT_ID`, two indexes and a self-referencing foreign key to `HEX_RECEIPTS` (`011-create-receipts.xml`). Receipts stored earlier were never checked, so they become `PENDING`. Their files can't be fingerprinted in SQL, so they get the placeholder `legacy:<RECEIPT_ID>`. It is not a SHA-256 digest and never equals a real fingerprint, so these receipts take part only in data-based (`SUSPECTED`) matching. Nothing re-checks them, so they stay `PENDING`:

```sql
BEGIN;
ALTER TABLE HEX_RECEIPTS ADD COLUMN CONTENT_FINGERPRINT VARCHAR(64);
UPDATE HEX_RECEIPTS SET CONTENT_FINGERPRINT = 'legacy:' || RECEIPT_ID;
ALTER TABLE HEX_RECEIPTS ALTER COLUMN CONTENT_FINGERPRINT SET NOT NULL;
ALTER TABLE HEX_RECEIPTS ADD COLUMN DUPLICATE_STATUS VARCHAR(16) NOT NULL DEFAULT 'PENDING';
ALTER TABLE HEX_RECEIPTS ALTER COLUMN DUPLICATE_STATUS DROP DEFAULT;
ALTER TABLE HEX_RECEIPTS ADD COLUMN DUPLICATE_OF_RECEIPT_ID VARCHAR(64);
CREATE INDEX IDX_RECEIPT_KB_FINGERPRINT ON HEX_RECEIPTS (KNOWLEDGE_BASE_ID, CONTENT_FINGERPRINT);
CREATE INDEX IDX_RECEIPT_KB_PURCHASE_DATE ON HEX_RECEIPTS (KNOWLEDGE_BASE_ID, PURCHASE_DATE);
ALTER TABLE HEX_RECEIPTS ADD CONSTRAINT FK_RECEIPT_DUPLICATE_OF
  FOREIGN KEY (DUPLICATE_OF_RECEIPT_ID) REFERENCES HEX_RECEIPTS (RECEIPT_ID);
UPDATE DATABASECHANGELOG SET MD5SUM = NULL
WHERE ID = '011-create-receipts' AND AUTHOR = 'hirannor'
  AND FILENAME = 'adapter/persistence/ddl/1.0.0/011-create-receipts.xml';
COMMIT;
```

**Moved event packages.** The same release moved the document pipeline's events into stage packages, which changes their type names in messages. Let running ingestion jobs finish before upgrading: messages still queued or in the outbox under the old names are dead-lettered as untrusted types, and their jobs wait for stall recovery to re-drive them. Any later move of an event class has the same effect and is noted here.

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
| Schema reconciliation SQL, moved event package, build or local setup | This document |
| Bug fix that changes documented behaviour or resolves a documented limitation or defect | The owning section and its "Limitations", the README limitations summary; remove the fixed issue's reference |
| Rename, move or removal of a documented class, setting, event, table or endpoint | Every document that names it, including diagrams |
| Regression prompts or expected answers | [RAG Evaluation](RAG-EVALUATION.md) |
| OCR preprocessing measurement | [OCR Preprocessing](OCR-PREPROCESSING.md) |
