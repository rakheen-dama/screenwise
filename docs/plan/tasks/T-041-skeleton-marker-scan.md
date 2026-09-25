---
id: T-041
title: "SKELETON marker scan for both modules and e2e, failing on done tasks"
phase: 1
status: done
owner: agent
model: opus
depends_on: [T-015]
human_gate: false
design_refs: [docs/adr/0008-walking-skeleton-first.md, docs/standards/definition-of-done.md]
---

## Goal

ADR 0008's guard against placeholders that never get replaced covers only `screenwise-core` today. Extend it to the app and the e2e suite, and make it fail when a marker names a task that is already done, so every thickening task is forced to remove the markers it completes.

## Scope

- `SkeletonMarkersTest` (core test) scans `screenwise-core/src` only (from T-010 follow-up 2 and T-012 follow-up 5; an app twin would have caught the two "Phase 2" markers T-012 first wrote). Refactor the scanner into a function that takes source roots and the task directory, and point it at `screenwise-core/src`, `screenwise-app/src` and `e2e/tests` from the existing test (it already resolves the repository root through `DataDirectory.find()`).
- Each `// SKELETON: completed by T-xxx` marker must name a task file whose front-matter `status` is not `done`; a done task fails the scan with the file, line and task id.
- Each `test.fixme(true, "T-xxx: ...")` in `e2e/tests` must name an existing task that is not done.
- Drop the assertion that the scan finds at least one marker (it would fail once T-026 removes the last core marker); keep the pattern self-test.
- ADR 0008's consequences paragraph names the extended check.

## Out of scope

- Retargeting markers that name the wrong task (T-015 did that in its gate PR).

## Acceptance criteria

- [x] Scanner tests over a temporary directory: a marker naming a missing task fails; a marker naming a done task fails with file, line and id; a marker naming a todo task passes; a malformed marker fails; an e2e `fixme` naming a done task fails.
- [x] Every marker in the repository passes the extended scan on this branch.
- [x] `docs/adr/0008-walking-skeleton-first.md` mentions the extended check; `./scripts/verify.sh` passes.

## Plan

- New test-support class `za.co.screenwise.core.testsupport.SkeletonMarkerScan` (test scope, so file I/O is fine): `problems(repository, roots, tasks)` walks each root (a missing root is itself a problem, so a moved directory cannot pass on nothing), reads every file line by line and returns one message per problem with `path:line`.
  - A line mentioning `SKELETON` must be `// SKELETON: completed by T-xxx`; a line with `test.fixme(` must be `test.fixme(true, "T-xxx: ...")`.
  - The named task must have a file `T-xxx-*.md` whose front-matter `status` is present and not `done`.
- `SkeletonMarkersTest` keeps the repository scan (now `screenwise-core/src`, `screenwise-app/src`, `e2e/tests`) and the pattern self-tests; the "at least one marker" assertion goes.
- `SkeletonMarkerScanTest` over `@TempDir`: missing task, done task (file, line, id), todo task passes, malformed marker, fixme naming a done task, malformed fixme, missing root.
- ADR 0008 consequences paragraph names the extended check.
- Risk: the scanner and its two test classes contain the patterns themselves, so those three files are excluded by repository path. Every other file under the roots is scanned whatever its type, and a task status outside the set `tasks.py` accepts is reported, so the scan cannot narrow silently.

## Follow-ups

- None. `e2e/tests` has no `fixme` today, so the fixme rule is proven only by `SkeletonMarkerScanTest`; the first spec written ahead of its feature exercises it for real.
