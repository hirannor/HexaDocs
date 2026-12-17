---
name: add-persistent-aggregate
description: Persist a new HexaDocs aggregate or add a relational table (e.g. document type, receipts, receipt items, products) — domain repository, JPA entity, Spring Data repository, mappers, adapter repository and Liquibase changeset. Use whenever a new table or persisted aggregate is needed.
---

# Persist a new aggregate

Reference: `domain/ingestionjob/`, `adapter/persistence/jpa/ingestionjob/`, `src/main/resources/adapter/persistence/ddl/1.0.0/003-create-ingestion-jobs.xml`.

These steps are the current default. If one doesn't fit, deviate deliberately and say why. Keep the dependency direction and the port boundaries. The hard rules stay: follow the Liquibase schema evolution policy (step 6) and never bypass checksum validation, entity and changeset must match (`validate`), and money is calculated in SQL.

1. **Domain.** In `domain/<agg>/` add the aggregate (`extends AggregateRoot`), `XId`, builder, commands and events (see `.claude/rules/domain.md`). Add a repository interface `XRepository` with `save`, `findById → Optional` and the needed `findBy…` methods, using domain types only.
   - **Shared technical table instead of a business aggregate** (reference: the transactional outbox): there is no aggregate, event or use case. Put a public `XRepository` interface with Javadoc, plus its record, in `infrastructure/<concern>/`, for example `infrastructure/messaging/outbox/OutboxRepository`. Its methods are the technical operations the table needs, not `save`/`findById`. Adapters that use it depend on this interface, never on the JPA adapter.
2. **Entity.** In `adapter/persistence/jpa/<agg>/`, create `XEntity`, following the existing table conventions by default:
   - `@Table(name = "HEX_<PLURAL>")`
   - `Long id` from `@SequenceGenerator(sequenceName = "<agg>_seq", allocationSize = 5)`
   - unique business id column `VARCHAR(64)`
   - upper-case column names; enums as `XEntity` mirrors with `@Enumerated(STRING)`
   - getters and setters, plus a no-arg constructor
   - Exception: when rows are inserted only by native SQL that takes the id from `nextval('<x>_seq')` (as `OutboxMessageEntity` does), map the id with `@Id` and no `@GeneratedValue`, so Hibernate-generated and native ids are never mixed. Document the reason on the entity.
3. **Spring Data.** Create `XSpringDataJpaRepository extends Repository<XEntity, Long>` and declare only the methods you need (`findByXId`, …).
   - Prefer derived queries and JPQL (`@Modifying @Query` for bulk deletes and updates).
   - Native queries are allowed where PostgreSQL-specific SQL is required, such as `INSERT … ON CONFLICT DO NOTHING` or `SELECT … FOR UPDATE SKIP LOCKED`. Give them a Javadoc saying why.
   - To update loaded rows, prefer dirty checking on managed entities inside the caller's transaction over update queries.
4. **Mapping.** In `mapping/`, add `XEntityToDomainMapper` and `XToEntityMapper` (`Function` classes, null-safe), plus `XModeller.applyChangesFrom(domain).to(entity)` if existing rows get updated. Map enums with an exhaustive `switch`.
5. **Adapter repository.** Create `JpaXRepository`, a package-private `@Repository` that implements `XRepository` and creates its mappers with `new` in the constructor. Don't copy the inverted naming in `conversation/`. Add `@Transactional` (REQUIRED) when callers may run without a transaction and the methods modify data or rely on managed entities.
6. **Liquibase.** Pre-release policy: HexaDocs is unreleased, so the changesets describe the current schema rather than its history. See the schema evolution policy in `.claude/rules/persistence.md`.
   - **New table or other independent object** (sequence, extension, BM25 index): create the next-numbered file `ddl/1.0.0/NNN-create-<things>.xml`, with `changeSet id="NNN-create-<things>" author="hirannor"`, the table, its indexes, and a sequence with `incrementBy="5"`. Include it in `bundle-init.xml`.
   - **Change to an existing table** (new column, index or constraint): edit that table's original changeset, for example `003-create-ingestion-jobs.xml`. Don't add an `NNN-add-…` changeset just to alter it. Don't retroactively merge unrelated historical changesets into it.
   - No defaults, backfills or compatibility logic that exist only for historical rows.
   - Editing an applied changeset changes its checksum. Every existing database then fails Liquibase validation at startup until it is reconciled. Never disable or bypass checksum validation (`validCheckSum ANY`, ignoring failures). Instead:
     - Name the reconciliation the local database needs and ask the user before applying it.
     - Default (non-destructive): one transaction that applies the same DDL by hand and clears the checksum of exactly that changeset, identified by `ID`, `AUTHOR` and `FILENAME` (`UPDATE DATABASECHANGELOG SET MD5SUM = NULL WHERE …`). Liquibase stores the new checksum on its next run.
     - Record the approved reconciliation SQL in `docs/DEVELOPMENT.md` ("Schema changes before the first release").
     - Deleting data, dropping schemas, removing Docker volumes or resetting the database needs explicit approval.
   - Add `context="hybrid"` only for ParadeDB-specific DDL.
   - Once HexaDocs is released, applied changesets become immutable and every change gets a new incremental changeset.
7. **Roadmap data** (Phase 3–4): store structured fields (amounts, quantities, dates) in typed columns, for example `NUMERIC` for money. Analytics must be SQL over these tables, not LLM calculations.
8. **Document** (same change, see `CLAUDE.md` → Documentation):
   - A new aggregate goes into the packages table in `docs/ARCHITECTURE.md`.
   - User-visible tables and their read-only SQL examples go into the owning topic document (receipts: `docs/INGESTION.md`).
   - The approved reconciliation SQL goes into `docs/DEVELOPMENT.md` (step 6).
   - A purely internal table with no documented behaviour needs no documentation change; say so in the summary.
9. **Verify.**
   - `./mvnw verify`.
   - Start the app against Postgres. `hibernate.hbm2ddl.auto: validate` fails at startup if the entity and changeset differ.
   - After editing an existing changeset: start once against the reconciled local database and once against a fresh, empty database, so the whole changelog still applies from scratch.
   - Check the table with read-only SQL.
   - Run the documentation check from `CLAUDE.md` → Verification.
