---
id: T-038
title: Latency benchmark and performance gate
phase: 1
status: todo
owner: agent
model: opus
depends_on: [T-034]
human_gate: false
design_refs: [docs/design/14-stack-deployment.md, docs/design/01-scope-requirements.md]
---

## Goal

A repeatable measurement of engine and API latency, so regressions are caught by numbers and not by feel.

## Scope

- JMH benchmarks for normalisation, matching, coverage, policy and the full engine, over a synthetic corpus shaped like group names (generated, seeded).
- An API-level load test (k6 or a small Java client) against `prof-test`, reporting p50, p95, p99; replaces the quick script from T-014.
- The load test includes the capacity profile from section 2 of `docs/design/01-scope-requirements.md`: 10 requests/s sustained and 50 requests/s for one minute, with the first-call latency targets still met (assumptions set 2026-09-25, H-006).
- A Maven profile `perf` that runs them; results written to `target/perf/` and summarised in the PR. Not part of the default `verify`.
- Thresholds file; `/phase-gate` reads it.

## Acceptance criteria

- [ ] Engine p99 under 5 ms and API p99 under 50 ms on the documented reference machine, or an inbox item explains the gap with profiling evidence.
- [ ] Benchmarks are deterministic enough that two runs differ by under 10%.

## Plan

## Follow-ups
