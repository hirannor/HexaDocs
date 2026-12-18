---
paths:
  - "src/main/java/**/adapter/persistence/**"
  - "src/main/resources/adapter/persistence/**"
---

# JPA persistence and Liquibase

- Reference implementation: `adapter/persistence/jpa/ingestionjob/` and `ddl/1.0.0/003-create-ingestion-jobs.xml`.
- Entity conventions:
  - Table `HEX_<PLURAL>` with upper-case column names.
  - BIGINT surrogate key from a `@SequenceGenerator` (`ALLOCATION_SIZE = 5`).
  - Business id column `VARCHAR(64)`, unique, not null.
  - `@Enumerated(STRING)` on an `XEntity` mirror enum, mapped to the domain enum with an exhaustive `switch`.
  - Exception: `outbox/OutboxMessageEntity` maps `@Id` without `@GeneratedValue`. Its rows are inserted only by a native `INSERT … ON CONFLICT DO NOTHING` that takes the id from `nextval('outbox_message_seq')`, so Hibernate never generates ids for it. This is intentional. Don't add a generator, and don't insert it with `save`.
- Queries:
  - Prefer derived queries and JPQL.
  - Native queries are allowed for PostgreSQL-specific operations (`ON CONFLICT`, `FOR UPDATE SKIP LOCKED`), with a Javadoc saying why.
  - Update loaded rows by dirty checking on managed entities within the caller's transaction.
  - When an aggregate can be changed concurrently by the pipeline and a scheduled process (ingestion jobs and stall recovery), load it for a state change with a row lock: a `@Lock(PESSIMISTIC_WRITE)` derived query exposed as `findByIdForUpdate`. The scheduled side claims rows with `FOR UPDATE SKIP LOCKED`. Plain `findById` is for reads only.
- Repository interfaces of shared technical concerns (the transactional outbox) live in `infrastructure/` (`infrastructure/messaging/outbox/OutboxRepository`), not in `domain/`. The JPA adapter implements them. Other adapters depend only on the interface.
- Repository naming:
  - `Jpa<Agg>Repository` is the package-private `@Repository` that implements the domain repository.
  - `<Agg>SpringDataJpaRepository extends Repository<Entity, Long>` declares its methods explicitly.
  - Outlier: `conversation/` uses the inverted names (`ConversationSpringDataJpaRepository` is the adapter). Don't copy that.
- Mappers live in `mapping/` as `Function` classes created with `new`. To update an existing entity, use `XModeller.applyChangesFrom(domain).to(entity)`.
- Schema evolution policy (pre-release: HexaDocs is unreleased and keeps no historical schemas):
  - A new table or other independent object gets a new file `ddl/<version>/NNN-<verb>-<thing>.xml`, included in `bundle-init.xml`, with `author="hirannor"`.
  - A change to an existing table goes into that table's original changeset (for example `UPDATED_AT`, `RECOVERY_ATTEMPTS`, `TEXT_EXTRACTED` and the unique `DOCUMENT_ID` in `003-create-ingestion-jobs.xml`). Don't add a changeset just to alter it, and don't add backfills or compatibility logic for historical rows. A foreign key to a table created by a later changeset lives in that later changeset (`FK_RECEIPT_LINE_ITEM_CATEGORY` in `013`).
  - Editing an applied changeset breaks checksum validation on existing databases. Never bypass validation (`validCheckSum ANY`, ignoring failures). Name the local reconciliation and ask before applying it. The default is one transaction with the matching DDL plus `MD5SUM = NULL` for exactly that changeset (by `ID`, `AUTHOR`, `FILENAME`). Give the reconciliation SQL in the PR or summary; it is not recorded in `docs/DEVELOPMENT.md`. Deleting data, dropping schemas or volumes, or resetting the database needs explicit approval. Verify on a fresh database too.
  - Once HexaDocs is released, applied changesets become immutable and every change is a new incremental changeset.
- Schema conventions:
  - Sequences use `incrementBy="5"`. BM25/ParadeDB DDL gets `context="hybrid"`.
  - `hibernate.hbm2ddl.auto` is `validate`, so entity and changeset must match exactly. Run the app against a DB to confirm.
- `vector_store` belongs to Liquibase (`006`, `007`), not Spring AI (`initialize-schema: false`). Its dimension comes from the `embeddingDimensions` changelog parameter.
- Structured data follows these conventions (receipts: `011-create-receipts.xml`). Further structured data (ROADMAP Phase 3–4) gets new tables the same way. Analytics are SQL queries, not LLM output.
- Documentation (see `CLAUDE.md` → Documentation): user-visible tables and their read-only SQL examples are described in `docs/INGESTION.md`; the `vector_store` and BM25 schema in `docs/RETRIEVAL-AND-CHAT.md` and `docs/CONFIGURATION.md`. A changed table, column or context updates them.
