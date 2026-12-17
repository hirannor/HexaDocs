---
name: implement-github-issue
description: Implement one HexaDocs GitHub issue end to end — analysis, branch, approved plan, implementation, verification, conventional commit, push and pull request. Manual only; run as /implement-github-issue <number>.
argument-hint: <issue-number>
disable-model-invocation: true
---

# Implement a GitHub issue

Input: `$ARGUMENTS` = issue number in `hirannor/HexaDocs`. If it is missing or not numeric, stop and ask.
The steps are the default workflow. Deviate only deliberately and say why. The project rules in `CLAUDE.md`, `.claude/rules/` and the other skills in `.claude/skills/` apply and are not repeated here.

## Safety constraints (unconditional)
- Never force-push (`--force`, `--force-with-lease`), skip hooks, or rewrite published history.
- Never discard, overwrite or silently stash changes you did not make.
- Never commit or push directly on the default branch.
- Never commit secrets, `.env`, `storage/`, `logs/` or unrelated files. Never read them either.
- Never describe or rely on roadmap capabilities as if they exist.
- Never recreate, restart, reconfigure or replace the user's containers, Compose selection (including a hardware overlay) or hardware settings without explicit approval, and never swap a GPU deployment for a CPU-only one. Runtime checks follow `CLAUDE.md` → Verification → Local runtime verification.
- Never merge the pull request, enable auto-merge, close the issue or delete branches. Leave the PR open for the user's manual review and merge.

## Needs a separate explicit request
Merging, closing the issue and deleting branches are never done by this workflow, even when asked in the same session, unless the user explicitly asks for that specific action. Pushing or opening a PR with failed or skipped required verification needs explicit approval too.

## Default completion workflow
Implement the approved plan → complete the required verification → commit and push → create the pull request → stop. The PR is part of the default workflow and needs no separate request. The user reviews and merges it manually.

## 0. Tooling
Use `gh` from PATH. If it is missing from PATH (common in the tool shells), use `C:\Program Files\GitHub CLI\gh.exe`. Confirm `gh auth status` and that `origin` is `hirannor/HexaDocs`. Stop only if neither works.

## 1. Issue analysis
1. `gh issue view <n> --json number,title,body,state,labels,milestone,url`. Extract requirements, acceptance criteria, the suggested branch, and the `Blocked by` (hard) and `Recommended after` (ordering only) sections.
2. Hard blockers (also check native dependencies via `gh api repos/hirannor/HexaDocs/issues/<n>/dependencies/blocked_by`):
   - **Implementation issue:** must be closed and its work merged into the default branch.
   - **Investigation or decision issue:** closed with documented findings is enough, no code merge needed. Any remediation or follow-up issue it spawned must also be resolved.
   - Any unresolved hard blocker: stop and report. An open `Recommended after` item: warn and continue.
3. Resolve open product or architecture questions (label `needs-decision`, or ambiguity in the issue) with the user via AskUserQuestion before planning.
4. Read the relevant existing code and the applicable rules and skills (`add-pipeline-event`, `add-persistent-aggregate`, `add-outbound-adapter`).
5. **Defect issues** (a `fix/` branch or a reported bug): diagnose with the `diagnosing-bugs` skill up to a confirmed hypothesis, within its Boundaries. Before plan approval that means read-only investigation, existing tests, non-destructive reproduction commands and scratchpad scripts only. No change to repository source or tests, not even temporarily; ask first if temporary instrumentation or a new failing test is needed. If the diagnosis is blocked or inconclusive, report the evidence and the blocker instead of retrying variations.

## 2. Branch
1. `git status --porcelain` must be empty. Otherwise stop and ask the user.
2. Default branch: `git symbolic-ref --short refs/remotes/origin/HEAD`. Then `git fetch origin`.
3. If the issue's branch exists locally or on origin, switch to it and only fast-forward it. Otherwise create it from `origin/<default>` with `git switch -c <branch> origin/<default> --no-track`.
4. Use the branch name written in the issue (prefixes `feature/ fix/ refactor/ chore/ docs/ test/`). If it has none, derive `feature/<n>-<slug>` and say so.

## 3. Plan and approval
Present a concise plan: scope, affected components and port boundaries, tests (the class or port each one exercises), for a defect the root cause and the regression test's seam (or the diagnosis blocker), risks including the merge risk (see step 7), the documentation impact (the documents the change will make stale per `CLAUDE.md` → Documentation, or "none" with the reason), and whether the full R01–R07 regression applies. Use plan mode or ExitPlanMode. **Make no code changes before explicit approval.**

## 4. Implementation
- Approved scope only. Preserve existing behaviour (especially PDF ingestion) unless the issue requires a change.
- Follow existing architecture and conventions. No unrelated refactoring or speculative abstractions.
- Add or update automated tests per `.claude/rules/testing.md`.
- Update the documentation as part of the implementation, not as a follow-up: follow `CLAUDE.md` → Documentation (assess, update only what became stale, one owner per fact). This applies to features, bug fixes, refactorings and configuration changes alike, and the issue does not need to ask for it.

## 5. Verification
- Run targeted tests, then `mvnw.cmd verify`.
- Apply the `CLAUDE.md` Verification section, including its Local runtime verification rules for any check that runs the app or model calls. The issue may add requirements (label `rag-regression`).
- Review the full diff, including untracked files, for scope creep and secrets. Temporary diagnostic instrumentation and repro files are gone (`git grep -n "DEBUG-"` finds none).
- Check every acceptance criterion and record the evidence.
- Run the documentation check from `CLAUDE.md` → Verification and record its result: the documents updated, or "No documentation changes needed" with the reason.
- Defects found but not fixed: list them as follow-up issue proposals for the PR and the completion report. Don't fix them in the issue's scope.
- Report failed checks and checks that could not be run (for example no Docker or Ollama, or AI-dependent verification paused by the GPU or memory check). Do not commit or push after a failed or skipped required check unless the user explicitly approves.

## 6. Commit and push
1. Stage explicit paths, never `git add -A`. Include the documentation updates in the same commit as the implementation.
2. Conventional commit, `<feat|fix|refactor|docs|test|chore>: <lowercase summary>`, with `Refs #<n>` in the body. Do not use `Closes`/`Fixes`. Add the session's Co-Authored-By trailer.
3. `git push -u origin <branch>`. If it is rejected, stop and report.

## 7. Pull request
1. Check for an existing PR for the branch (`gh pr list --head <branch> --state all`). If one is open, update its body instead of creating another.
2. Otherwise `gh pr create --base <default> --head <branch>` with the commit's conventional title. The body has a summary (for a defect, the confirmed root cause), `Refs #<n>` (never `Closes`/`Fixes`), a merge-risk line, the verification results including skipped checks, a documentation section (documents updated, or "No documentation changes needed" with the reason), defects found but not fixed as follow-up issue proposals, and the session's PR attribution line.
   - **Merge risk:** whether the change is a one-way or a two-way door (can a revert undo it?) and its blast radius in a few words. One-way examples: an edited Liquibase changeset that needs local schema reconciliation, a moved event package, an embedding model or dimension change that needs re-indexing.
3. Leave it open. Do not merge it, enable auto-merge, close the issue or delete the branch. Report the PR URL and stop.

## 8. Completion report
Issue number and title · branch · implementation summary · changed files · documentation updates (or "No documentation changes needed" with the reason) · acceptance criteria results · test and verification results (including skipped checks) · merge risk · commit hash · push status · PR URL and state (open, awaiting manual review) · remaining risks · branch link `https://github.com/hirannor/HexaDocs/tree/<branch>`.
