---
id: T-010
title: "Skeleton 1 of 6: core engine end to end on synthetic tokens"
phase: 1
status: in_progress
owner: agent
model: fable
depends_on: [T-003, T-004, T-005]
human_gate: false
design_refs: [docs/design/02-architecture.md, docs/design/04-tier1-pipeline.md, docs/design/09-policy-profiles.md, docs/adr/0002-signals-separate-from-verdicts.md, docs/adr/0003-in-process-first-call.md, docs/adr/0008-walking-skeleton-first.md]
---

## Goal

The whole Tier 1 shape in `screenwise-core`, each stage as thin as it can be while still real: `ScreeningEngine.screen(request)` returns a verdict with reason codes and versions from an immutable `EngineSnapshot`. Later tasks thicken each stage; none of them should need to change the shape.

## Scope

- `normalise`: a `Normaliser` interface producing `List<NormalisedText>` (candidate plus offset map). One implementation with two steps: NFKC and `Locale.ROOT` case folding. Multi-candidate steps come in T-020.
- `match`: `LexiconMatcher` over an Aho-Corasick automaton built from `LexiconEntry` rows, WHOLE_WORD mode only, exact matches only, emitting `Signal`s with entry id and span. Modes, allow-phrases and fuzzy come in T-021 and T-022.
- `match`: `RestrictedNameMatcher` with EXACT rule only (T-023 completes it).
- `vocab`: `BenignVocabulary` as a hash set with a coverage signal (T-024 completes it).
- `policy`: `PolicyProfile` with the five rules in order but only rules 1, 2 and 5 active: restricted name blocks, any HIGH or SEVERE lexicon hit blocks, coverage below a threshold reviews; otherwise allow. Thresholds and calibration come in T-025.
- `engine`: `EngineSnapshot` (all of the above plus `Versions`), `SnapshotBuilder` from the T-004 loaders, `ScreeningEngine` holding an `AtomicReference<EngineSnapshot>` with `swap`, and no-op `ModelScorer` and `ExemplarSimilarity` extension points.
- Every placeholder carries a comment `// SKELETON: completed by T-0xx`.
- Golden-set harness (T-005) runs `data/examples/golden-set-synthetic.jsonl` through the real engine in `verify`.

## Acceptance criteria

- [ ] The four synthetic golden items produce their expected verdicts (ALLOW for known-benign, BLOCK for the HIGH term, BLOCK for the restricted name, REVIEW for unknown tokens).
- [ ] Concurrency test: continuous screening while snapshots swap; every result carries exactly one snapshot's versions.
- [ ] Core stays pure Java (ArchUnit) and meets its coverage gate.
- [ ] Every `SKELETON` comment names an existing task id (a test greps for them and checks against `docs/plan/tasks`).

## Plan

## Follow-ups
