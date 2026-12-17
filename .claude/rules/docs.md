---
paths:
  - "README.md"
  - "docs/**"
---

# Documentation authoring

Which document owns which content, and when it must be updated, is in `CLAUDE.md` → Documentation. These are the authoring conventions.

- **Facts come from the implementation.** Check every statement against the code, `application.yaml`, `.env.example`, `docker-compose*.yaml`, the `Dockerfile`, the Liquibase changesets and, where needed, the running stack. Keep what is correct, correct what is wrong, add what is missing, and never drop relevant content silently.
- **Targeted edits.** Update only what the implementation change made stale: the affected sentences, rows, diagram nodes and limitations. Don't restyle or rewrite unaffected sections, and don't touch documentation that the change does not affect.
- **One owner per fact.** A setting, procedure, table or diagram exists in exactly one document; others link to it. Each environment variable appears in exactly one table, in `docs/CONFIGURATION.md`. The README holds summaries that link to their owning document.
- **Implemented vs. planned.** Describe only implemented behaviour as existing. Planned work goes into `docs/ROADMAP.md` and the README status table; a topic document mentions it only in a labelled `> **Planned:**` note linking to the roadmap. Describe known defects as they behave today and link their open issue.
- **File layout.** A `docs/` file is named `UPPER-KEBAB.md` and starts with `# <emoji> HexaDocs — <Title>`, a one-line purpose, `[← Back to the README](../README.md)` and, with more than three sections, a `## Contents` list. Prefer H2/H3 headings without emoji or punctuation, so their anchors stay simple.
- **Settings tables** use `Variable | Default | Description`, plus a `Source` column (`yaml`, `code`, `Dockerfile`, `Compose`) where the default is not in `application.yaml`. Topic documents link to the `docs/CONFIGURATION.md` section instead of repeating a table.
- **Diagrams** are fenced `mermaid` text next to the content they explain, never images. Use the existing `classDef` palette: `inbound` `#1e3a5f/#60a5fa`, `core` `#3b2d63/#a78bfa`, `shared` `#5b3a1e/#f59e0b`, `outbound` `#164e3e/#34d399`, `external` `#334155/#94a3b8`. Close every fence. Workflow sketches are fenced `text` blocks.
- **Links** are relative (`docs/X.md#anchor` from the README, `X.md#anchor` within `docs/`). Anchors follow GitHub's heading slugs. Check every link and anchor after a change.
- **Terminology** follows the code: knowledge base, ingestion job, document type, media type, stage, and the exact event, class and setting names.
- **Images.** Every file under `images/` must be referenced by a document. Remove unreferenced images.
- **Code comments** that point to documentation name the owning `docs/` file (for example `docs/EVENT-DELIVERY.md`), never "the README".
