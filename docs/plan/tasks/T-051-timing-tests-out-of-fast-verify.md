---
id: T-051
title: Timing and scale tests out of verify --fast, with their measurements kept
phase: 1
status: todo
owner: agent
model: opus
depends_on: [T-026]
human_gate: false
design_refs: [docs/standards/testing-strategy.md, docs/plan/gates/phase-1-gate.md]
---

## Goal

Restore the inner loop. `EngineSnapshotScaleTest`, `LexiconMatcherTimingTest`, `NormalisationTimingTest` and `VocabularyIndexScaleTest` take about 78 s of the 87 s core suite, and `./scripts/verify.sh --fast` runs all of them (T-026 follow-up 1). Two of them report figures through `TestReporter`, which Surefire drops in this build, so the numbers land nowhere (follow-up 2).

## Scope

- A JUnit tag (for example `timing`) on every test class that asserts a latency, a throughput or a heap bound at the reference data size. `./scripts/verify.sh --fast` excludes the tag; `./scripts/verify.sh` and CI's `build` job keep it.
- A test that proves the tag is complete: every test class in core that references the reference-data builder or asserts on nanoTime-based measurements carries the tag (so a new timing test cannot slip into the fast loop unnoticed).
- Every tagged test writes its figures under `screenwise-core/target/measurements/` as `EngineSnapshotScaleTest` already does, so CI's `unit-reports` artefact keeps them.
- `docs/standards/testing-strategy.md` and the root `CLAUDE.md` command table say what `--fast` runs.

## Out of scope

- Changing any threshold the tagged tests assert.
- The JMH benchmarks and `perf/` (T-038; they already run only through `scripts/perf.sh`).

## Acceptance criteria

- [ ] `./scripts/verify.sh --fast` runs no test carrying the tag, and `./scripts/verify.sh` runs all of them, shown by Surefire counts in the PR.
- [ ] A unit test fails when a timing or scale test class lacks the tag, proven by a fixture.
- [ ] Every tagged test leaves its figures under `target/measurements/`.
- [ ] `./scripts/verify.sh` passes.

## Plan

(The implementing agent writes this before coding.)

## Follow-ups

(Proposed new tasks discovered while working.)
