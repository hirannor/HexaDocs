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
- Repository interfaces of shared technical concerns (the transactional outbox) live in `infrastructure/` (`infrastructure/messaging/outbox/OutboxRepository`), not in `domain/`. The JPA adapter implements them. Other adapters depend only on the interface.
- Repository naming:
  - `Jpa<Agg>Repository` is the package-private `@Repository` that implements the domain repository.
  - `<Agg>SpringDataJpaRepository extends Repository<Entity, Long>` declares its methods explicitly.
  - Outlier: `conversation/` uses the inverted names (`ConversationSpringDataJpaRepository` is the adapter). Don't copy that.
- Mappers live in `mapping/` as `Function` classes created with `new`. To update an existing entity, use `XModeller.applyChangesFrom(domain).to(entity)`.
- Schema changes:
  - Each change is a new file `ddl/<version>/NNN-<verb>-<thing>.xml`, included in `bundle-init.xml`, with `author="hirannor"`. Never edit an applied changeset.
  - Sequences use `incrementBy="5"`. BM25/ParadeDB DDL gets `context="hybrid"`.
  - `hibernate.hbm2ddl.auto` is `validate`, so entity and changeset must match exactly. Run the app against a DB to confirm.
- `vector_store` belongs to Liquibase (`006`, `007`), not Spring AI (`initialize-schema: false`). Its dimension comes from the `embeddingDimensions` changelog parameter.
- Planned (ROADMAP Phase 3–4): structured receipt data goes into new relational tables following these conventions. Analytics are SQL queries, not LLM output.
