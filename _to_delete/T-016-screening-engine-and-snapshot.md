---
id: T-016
title: ScreeningEngine facade and immutable EngineSnapshot, wired to the golden harness
phase: 1
status: todo
owner: agent
model: fable
depends_on: [T-005, T-011, T-012, T-013, T-014, T-015]
human_gate: false
design_refs: [docs/design/02-architecture.md, docs/design/04-tier1-pipeline.md, docs/adr/0003-in-process-first-call.md]
---

## Goal

One entry point that runs the whole Tier 1 pipeline against an immutable, versioned snapshot that can be swapped atomically.

## Scope

- `EngineSnapshot`: lexicon automaton, fuzzy index, restricted names, vocabulary, policy profiles, `Versions`. Built by a `SnapshotBuilder` from loaded data.
- `ScreeningEngine.screen(request)`: normalise, match, coverage, aggregate signals, evaluate policy, return `ScreeningResult` with versions. Holds the snapshot in an atomic reference; `swap(snapshot)` is safe during traffic.
- Extension points (interfaces only) for the model scorer and exemplar similarity that arrive in Phase 3; default no-op implementations.
- Golden-set harness runs against the real engine using `data/examples` and synthetic items.

## Acceptance criteria

- [ ] End-to-end tests over synthetic data produce expected verdicts, reason codes and versions.
- [ ] Concurrency test: continuous screening while snapshots swap; every result is internally consistent with exactly one snapshot's versions.
- [ ] Engine p99 under 5 ms for 100 code points on the example data after warm-up; numbers in the PR.
- [ ] Golden-set harness runs in `verify`.

## Plan

## Follow-ups
