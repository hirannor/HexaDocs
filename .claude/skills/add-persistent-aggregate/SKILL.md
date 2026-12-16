---
name: add-persistent-aggregate
description: Persist a new HexaDocs aggregate or add a relational table (e.g. document type, receipts, receipt items, products) — domain repository, JPA entity, Spring Data repository, mappers, adapter repository and Liquibase changeset. Use whenever a new table or persisted aggregate is needed.
---

# Persist a new aggregate

Reference: `domain/ingestionjob/`, `adapter/persistence/jpa/ingestionjob/`, `src/main/resources/adapter/persistence/ddl/1.0.0/003-create-ingestion-jobs.xml`.

These steps are the current default. If one doesn't fit, deviate deliberately and say why. Keep the dependency direction and the port boundaries. The hard rules stay: never modify an applied changeset, entity and changeset must match (`validate`), and money is calculated in SQL.

1. **Domain.** In `domain/<agg>/` add the aggregate (`extends AggregateRoot`), `XId`, builder, commands and events (see `.claude/rules/domain.md`). Add a repository interface `XRepository` with `save`, `findById → Optional` and the needed `findBy…` methods, using domain types only.
2. **Entity.** In `adapter/persistence/jpa/<agg>/`, create `XEntity`, following the existing table conventions by default:
   - `@Table(name = "HEX_<PLURAL>")`
   - `Long id` from `@SequenceGenerator(sequenceName = "<agg>_seq", allocationSize = 5)`
   - unique business id column `VARCHAR(64)`
   - upper-case column names; enums as `XEntity` mirrors with `@Enumerated(STRING)`
   - getters and setters, plus a no-arg constructor
3. **Spring Data.** Create `XSpringDataJpaRepository extends Repository<XEntity, Long>` and declare only the methods you need (`findByXId`, …).
4. **Mapping.** In `mapping/`, add `XEntityToDomainMapper` and `XToEntityMapper` (`Function` classes, null-safe), plus `XModeller.applyChangesFrom(domain).to(entity)` if existing rows get updated. Map enums with an exhaustive `switch`.
5. **Adapter repository.** Create `JpaXRepository`, a package-private `@Repository` that implements `XRepository` and creates its mappers with `new` in the constructor. Don't copy the inverted naming in `conversation/`.
6. **Liquibase.**
   - Create the next-numbered file `ddl/1.0.0/NNN-create-<things>.xml`: `changeSet id="NNN-create-<things>" author="hirannor"`, table, indexes, and a sequence with `incrementBy="5"`.
   - Include it in `bundle-init.xml`. Never modify an existing changeset.
   - Add `context="hybrid"` only for ParadeDB-specific DDL.
7. **Roadmap data** (Phase 3–4): store structured fields (amounts, quantities, dates) in typed columns, for example `NUMERIC` for money. Analytics must be SQL over these tables, not LLM calculations.
8. **Verify.**
   - `./mvnw verify`.
   - Start the app against Postgres. `hibernate.hbm2ddl.auto: validate` fails at startup if the entity and changeset differ.
   - Check the table with read-only SQL.
