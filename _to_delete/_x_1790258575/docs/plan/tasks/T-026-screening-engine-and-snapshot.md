---
id: T-026
title: "Complete the engine: signal aggregation, confidence, hardening"
phase: 1
status: todo
owner: agent
model: fable
depends_on: [T-021, T-022, T-023, T-024, T-025]
human_gate: false
design_refs: [docs/design/02-architecture.md, docs/design/04-tier1-pipeline.md, docs/adr/0003-in-process-first-call.md]
---

## Goal

The skeleton engine (T-010) has the right shape with thin stages. Once T-020 to T-025 have thickened each stage, bring them together: aggregate signals across candidates and sources, define confidence, and harden the snapshot lifecycle.

## Scope

- Signal aggregation: combine lexicon, fuzzy, restricted, coverage and the (still no-op) model and similarity signals per category; deduplicate across candidates; document the combination rule in `docs/design/09-policy-profiles.md`.
- Confidence: a documented, tested definition used by the API response.
- Snapshot lifecycle: builder validation errors, memory footprint measured for a 50,000-entry lexicon and 2 million vocabulary tokens, swap under sustained load.
- Remove every `SKELETON` comment that this task completes.

## Acceptance criteria

- [ ] Golden harness on `data/examples` and on the synthetic evasion cases passes at the committed baselines.
- [ ] Concurrency test from T-010 still passes with the full pipeline; engine p99 under 5 ms for 100 code points after warm-up, numbers in the PR.
- [ ] No `SKELETON` comment in `screenwise-core` refers to a task that is done.

## Plan

## Follow-ups
