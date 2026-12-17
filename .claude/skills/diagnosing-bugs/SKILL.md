---
name: diagnosing-bugs
description: Diagnosis loop for hard bugs and performance regressions. Use when the user says "diagnose"/"debug this", or reports something broken/throwing/failing/slow.
---

<!--
Adapted from the `diagnosing-bugs` skill by Matt Pocock, https://github.com/mattpocock/skills
(skills/engineering/diagnosing-bugs/SKILL.md at commit 61703f8f71d668e40369940cc95e0d758d02e67b).
MIT License, Copyright (c) 2026 Matt Pocock; the full license text is in LICENSE in this folder.
Modified for HexaDocs: project feedback loops, approval and environment boundaries, timebox,
no human-in-the-loop script.
-->

# Diagnosing Bugs

A discipline for hard bugs. Skip phases only when explicitly justified.

When exploring the codebase, read `CLAUDE.md`, the `.claude/rules/` file for the layer you are in, and the owning document in `docs/` (ownership map in `CLAUDE.md` → Documentation) to get a clear mental model of the relevant modules.

## Boundaries

- **Until the change is approved** (in `/implement-github-issue`, the plan in step 3; outside it, the user's go-ahead for the fix): read-only investigation, existing tests, non-destructive reproduction commands and isolated scripts in the session scratchpad only. Do not modify repository source files or tests, not even temporarily, and keep the working copy on its branch.
- **Temporary instrumentation or a new failing test** in the repository needs the user's explicit permission first, unless an approved plan already covers it.
- **The user's existing environment:** event replay, outbox manipulation and dead-letter queue replay need explicit approval. Prefer an isolated environment (a unit test with mocked ports, or a disposable stack). Read-only SQL and read-only requests are fine. Runs against real services follow `CLAUDE.md` → Verification → Local runtime verification.
- **Timebox:** don't retry variations of the same approach. If a way of building the loop fails, try a different kind from the list below. When diagnosis is blocked or inconclusive, stop and report the evidence gathered, what was tried and the blocker.

## Redact

This skill has you show commands, outputs and captured artifacts. **Redact every secret first**: write `<REDACTED>` in its place. Build loops against env vars, so the credential stays in the environment rather than in what you show. Captured artifacts carry auth headers: quote only the lines that carry the signal.

Never read `.env`, `storage/` or `logs/`. When a log or stored file holds the signal, ask the user for a redacted excerpt.

If the redacted output is not enough to diagnose the bug, say so and ask the user.

## Phase 1: Build a feedback loop

**This is the skill.** Everything else is mechanical. If you have a **tight** pass/fail signal for the bug (one that goes red on _this_ bug), you will find the cause; bisection, hypothesis-testing, and instrumentation all just consume it. If you don't have one, no amount of staring at code will save you.

Spend disproportionate effort here, within the boundaries above.

### Ways to construct one, in roughly this order

1. **Failing test** at whatever seam reaches the bug: an existing test run with `mvnw.cmd -Dtest=XTest test`, or a new one once permitted (see Boundaries). Conventions: `.claude/rules/testing.md`.
2. **HTTP request** against the running stack (`/api/documents/upload`, `/api/documents/{documentId}/ingestion`, `/api/chat`, `/api/knowledge-bases`, `/api/conversations`).
3. **Read-only SQL** on ingestion job, document, receipt and outbox state (`HEX_*` tables, `vector_store`).
4. **Retrieval or answer bugs:** the R01–R07 queries in `docs/RAG-EVALUATION.md`, with `samples/hexadocs_rag_test.pdf`.
5. **Replay a captured input** (a sample file, an event payload) through the code path in isolation, in a test or a scratchpad harness, not against the user's environment.
6. **Throwaway harness** in the scratchpad: a minimal subset of the system (one class, mocked ports) that exercises the bug code path with a single call.
7. **Property / fuzz loop.** If the bug is "sometimes wrong output", run many generated inputs and look for the failure mode.
8. **Bisection harness.** If the bug appeared between two known states (commit, dataset, version), automate "build at state X, check, repeat" so you can `git bisect run` it, in a separate `git worktree` under the scratchpad, never in the working copy. Remove the worktree afterwards.
9. **Differential loop.** Run the same input through old-version vs new-version (or two configs) and diff outputs; check out the old version the same way as in item 8.
10. **Human in the loop.** Last resort. Give the user one exact step at a time to run with `!` in the prompt, so its output lands in the conversation.

Build the right feedback loop, and the bug is 90% fixed.

### Tighten the loop

Treat the loop as a product. Once you have _a_ loop, **tighten** it:

- Can I make it faster? (Narrow the test scope, skip unrelated setup.)
- Can I make the signal sharper? (Assert on the specific symptom, not "didn't crash".)
- Can I make it more deterministic? (Pin time, isolate the filesystem, stub the model call.)

A 30-second flaky loop is barely better than no loop; a 2-second deterministic one is tight, a debugging superpower.

### Non-deterministic bugs

The goal is not a clean repro but a **higher reproduction rate**. Loop the trigger, parallelise, add stress, narrow timing windows. A 50%-flake bug is debuggable; 1% is not, so keep raising the rate until it's debuggable.

### When you cannot build a loop

Stop and say so explicitly. List what you tried. Ask the user for: (a) access to whatever environment reproduces it, (b) a redacted captured artifact (log excerpt, payload, screenshot with timestamps), or (c) permission to add temporary instrumentation. Do **not** proceed to hypothesise without a loop.

### Completion criterion: a tight loop that goes red

Phase 1 is done when the loop is **tight** and **red-capable**: you can name **one command** (a test invocation, a request, a query, a scratchpad script) that you have **already run at least once** (show the invocation and its output, redacted), and that is:

- [ ] **Red-capable**: it drives the actual bug code path and asserts the **user's exact symptom**, so it can go red on this bug and green once fixed. Not "runs without erroring"; it must be able to _catch this specific bug_.
- [ ] **Deterministic**: same verdict every run (flaky bugs: a pinned, high reproduction rate, per above).
- [ ] **Fast**: seconds, not minutes.
- [ ] **Agent-runnable**: you can run it unattended; a human in the loop only as in item 10.

If you catch yourself reading code to build a theory before this command exists, **stop: jumping straight to a hypothesis is the exact failure this skill prevents.** No red-capable command, no Phase 2.

## Phase 2: Reproduce + minimise

Run the loop. Watch it go red as the bug appears.

Confirm:

- [ ] The loop produces the failure mode the **user** described, not a different failure that happens to be nearby. Wrong bug = wrong fix.
- [ ] The failure is reproducible across multiple runs (or, for non-deterministic bugs, reproducible at a high enough rate to debug against).
- [ ] You have captured the exact symptom (error message, wrong output, slow timing) so later phases can verify the fix actually addresses it.

### Minimise

Once it's red, shrink the repro to the **smallest scenario that still goes red**. Cut inputs, callers, config, data, and steps **one at a time**, re-running the loop after each cut, and keep only what's load-bearing for the failure.

Why bother: a minimal repro shrinks the hypothesis space in Phase 3 (fewer moving parts left to suspect) and becomes the clean regression test in Phase 5.

Done when **every remaining element is load-bearing**: removing any one of them makes the loop go green.

Do not proceed until you have reproduced **and** minimised.

## Phase 3: Hypothesise

Generate **3–5 ranked hypotheses** before testing any of them. Single-hypothesis generation anchors on the first plausible idea.

Each hypothesis must be **falsifiable**: state the prediction it makes.

> Format: "If <X> is the cause, then <changing Y> will make the bug disappear / <changing Z> will make it worse."

If you cannot state the prediction, the hypothesis is a vibe: discard or sharpen it.

**Show the ranked list to the user before testing.** They often have domain knowledge that re-ranks instantly ("we just deployed a change to #3"), or know hypotheses they've already ruled out. Cheap checkpoint, big time saver. Don't block on it; proceed with your ranking if the user is AFK.

## Phase 4: Instrument

Each probe must map to a specific prediction from Phase 3. **Change one variable at a time.** Probes inside the repository follow the Boundaries above.

Tool preference:

1. **Debugger inspection** if the environment supports it. One breakpoint beats ten logs.
2. **Targeted logs** at the boundaries that distinguish hypotheses.
3. Never "log everything and grep".

**Tag every debug log** with a unique prefix in the project's log format, e.g. `LOGGER.info("[DEBUG-a4f2] Action | key={}", value)`. Cleanup at the end becomes a single grep. Untagged logs survive; tagged logs die.

**Perf branch.** For performance regressions, logs are usually wrong. Instead: establish a baseline measurement (timing harness, profiler, query plan with `EXPLAIN`), then bisect. Measure first, fix second.

## Phase 5: Fix + regression test

Write the regression test **before the fix**, but only if there is a **correct seam** for it.

A correct seam is one where the test exercises the **real bug pattern** as it occurs at the call site. If the only available seam is too shallow (single-caller test when the bug needs multiple callers, unit test that can't replicate the chain that triggered the bug), a regression test there gives false confidence.

**If no correct seam exists, that itself is the finding.** Note it, and list it as a follow-up issue proposal: the codebase architecture is preventing the bug from being locked down.

If a correct seam exists:

1. Turn the minimised repro into a failing test at that seam.
2. Watch it fail. If you forced the red by mutating code or a fixture, `git diff` to prove the mutation landed before you trust it.
3. Apply the fix.
4. Watch it pass.
5. Re-run the Phase 1 feedback loop against the original (un-minimised) scenario.

## Phase 6: Cleanup

Required before declaring done, and before any commit:

- [ ] Original repro no longer reproduces (re-run the Phase 1 loop)
- [ ] Regression test passes (or absence of seam is documented)
- [ ] All `[DEBUG-...]` instrumentation removed: `git grep -n "DEBUG-"` finds none, and `git status` shows no temporary files
- [ ] Throwaway harnesses deleted, or left only in the session scratchpad
- [ ] The hypothesis that turned out correct is stated in the commit / PR message, so the next debugger learns
