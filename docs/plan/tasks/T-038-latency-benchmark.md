---
id: T-038
title: Latency benchmark and performance gate
phase: 1
status: in_progress
owner: agent
model: opus
depends_on: [T-026, T-034]
human_gate: false
design_refs: [docs/design/14-stack-deployment.md, docs/design/01-scope-requirements.md]
---

## Goal

A repeatable measurement of engine and API latency at the assumed capacity, so regressions are caught by numbers and not by feel, and the Phase 1 exit criterion (engine p99 under 5 ms, API p99 under 50 ms) has evidence.

## Scope

**Delivered by the skeleton (T-014, T-012, T-013):** `e2e/load/p99.mjs`, a sequential probe (1,000 requests after warm-up) that measured `/v1/screen` at p99 8.6 to 9.9 ms through the skeleton and 6.4 to 8.0 ms through the security chain, against an HTTP floor of 5.5 ms; the numbers are in `PROGRESS.md`.

**Remaining:**

- JMH benchmarks (test scope, no runtime dependency) for normalisation, matching, coverage, policy and the full engine over a seeded synthetic corpus shaped like group names, run through a Maven profile `perf`, results in `target/perf/`. Not part of `verify`.
- An API load test with concurrency: extend the Node probe into `e2e/load/load.mjs` (no new tool; Node is already required) running the capacity profile from section 2 of `01-scope-requirements.md`: 10 requests/s sustained for a few minutes and 50 requests/s for one minute, reporting p50, p95, p99, max and error count, against `prof-test`.
- `perf/thresholds.json`: engine p99 5 ms, API p50 10 ms and p99 50 ms, zero errors under the capacity profile; `/phase-gate` reads it.
- The reference machine documented (the owner's machine and the CI runner class), and the numbers from both in the PR.

## Out of scope

- Profiling fixes beyond what the numbers demand (propose tasks), model inference budgets (Phase 3).

## Acceptance criteria

- [ ] Engine p99 under 5 ms and API p99 under 50 ms (p50 under 10 ms) on the documented reference machine under the capacity profile, or an inbox item explains the gap with profiling evidence.
- [ ] Zero failed requests at 50 requests/s for one minute against `prof-test`.
- [ ] Benchmarks are deterministic enough that two runs differ by under 10%.
- [ ] `./scripts/verify.sh` still runs in its time budget (the benchmarks are not in it).

## Plan

## Follow-ups
