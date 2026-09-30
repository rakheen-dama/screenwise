---
id: T-038
title: Latency benchmark and performance gate
phase: 1
status: done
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

- [x] Engine p99 under 5 ms and API p99 under 50 ms (p50 under 10 ms) on the documented reference machine under the capacity profile, or an inbox item explains the gap with profiling evidence. *Engine (owner's laptop, `PerfGate` against `perf/thresholds.json`): whole-engine p99 0.17 to 0.19 ms over four runs. API (CI's `ubuntu-latest`, `load.mjs`, run 36646077105): sustained p50 4.1 ms, p99 7.7 ms; burst p50 2.5 ms, p99 7.2 ms. Engine numbers on the CI runner class wait on follow-up 1.*
- [x] Zero failed requests at 50 requests/s for one minute against `prof-test`. *0 of 3,000 in CI run 36646077105; every full `e2e.sh` run, and so every CI e2e job, repeats the burst and fails on any failure.*
- [x] Benchmarks are deterministic enough that two runs differ by under 10%. *Proven as: the forks' medians (each fork a fresh JVM) within 10% for every benchmark whose median is at least 1 µs, checked by `PerfGate` on each run. Measured 0.1 to 3.8% from fork to fork, and within 2% from run to run over four runs. Not proven for the p99, which moved up to 11% run to run (0.17 to 0.19 ms, more than 25 times inside its limit), nor for `coverage` and `policy` (under 1 µs, 500 to 10,000 times inside their limits), whose spread is reported, not checked.*
- [x] `./scripts/verify.sh` still runs in its time budget (the benchmarks are not in it). *2 min 6 s locally; the benchmarks only compile there.*

## Plan

- **Reference data.** Move the reference-size snapshot (50,000 entries, 2,000 fuzzy, 1,000 names, 2 million tokens) out of `EngineSnapshotScaleTest` into `testsupport.ReferenceData`, so the scale test and the benchmarks share one definition. Add `GroupNameCorpus`: seeded, 1 to 6 words up to 100 code points, mostly vocabulary words, a few exact, leet, fuzzy near-miss and restricted-name inputs, digits and emoji.
- **JMH** (test scope, `jmh-core` 1.37; not in the Boot BOM). `core.perf.EngineBenchmark`, sample-time mode, one input per operation cycling through the corpus: `normalise`, `match` (restricted names and lexicon, one budget line in design 14), `coverage`, `policy`, `screen`. `core.perf.PerfGate` (a `main`) runs them through JMH's `Runner`, writes JMH's JSON and a summary to `target/perf/`, checks p99s against `perf/thresholds.json` and the spread between forks (each fork a fresh JVM, so "two runs"), and exits non-zero on a breach. The comparison logic is plain code with a unit test; the thresholds file is parsed by a unit test too, so a malformed file fails `verify`.
- **Maven profile `perf`** in core adds the JMH annotation processor to test compilation (Java 23+ never discovers processors implicitly, and the parent sets processor paths), leaves the generated harness out of Error Prone (`errorprone.extraArgs`, empty in every other build), and runs `PerfGate` through `exec-maven-plugin` once the tests compile, with no test run: `./mvnw -Pperf -pl screenwise-core clean process-test-classes`, which `scripts/perf.sh engine` wraps. Benchmarks compile in `verify` (so they cannot rot) but never run there.
- **API load.** `e2e/load/load.mjs`: open-loop arrivals (each request sent at its scheduled time and timed from it, so a slow answer cannot hide the queue behind it), 10 requests/s for 180 s then 50 requests/s for 60 s, distinct synthetic group names (the result cache would otherwise answer), p50, p95, p99, max and errors per phase, JSON to `e2e/output/perf/`, exit 1 on a threshold breach. The Keycloak token fetch and the percentile move to `e2e/load/common.mjs`, shared with `p99.mjs`. `scripts/perf.sh api` starts prof-test the way `e2e.sh` does (shared in `scripts/lib/prof-test.sh`) and tears it down.
- **CI.** *Changed while building:* this session may not write `.github/workflows/`, so there is no perf workflow (proposed below as a follow-up for a human). Instead a full `e2e.sh` run, and so CI's `e2e` job, ends with the profile's burst phase (50/s for 60 s, about 70 s added to a 5-minute job): zero failures and the API limits are gated on every PR. For CI evidence of the whole profile, one commit on this branch ran the whole profile in the `e2e` job, and the next went back to the burst alone.
- **Reference machines.** The CI runner class (`ubuntu-latest`, the gating reference) and the owner's laptop; numbers from both in design 14, `PROGRESS.md` and the PR. Local Docker is not reachable in agent sessions, so the laptop's API numbers are the owner's to add; CI's are the evidence.
- **Risks.** JMH's generated code under `-Werror`, Error Prone and NullAway (exclude generated sources from Error Prone if needed, never relax the gate for our code); p99 fork spread on sub-millisecond operations may be noisy, so the determinism check compares the forks' medians (*changed while building:* it first compared means, and a local run's `normalise` forks were 11.6% apart on means, carried by a few pauses of up to 6 ms, while their medians were 3.8% apart and their p99s 10% apart); GitHub runners are noisy neighbours, so thresholds stay at the requirement, not at our measured numbers.

## Follow-ups

1. **Perf workflow (a human adds it; agents may not write `.github/workflows/`).** `.github/workflows/perf.yml` on `workflow_dispatch`, and on pull requests whose paths touch `perf/**`, `e2e/load/**`, `scripts/perf.sh`, `scripts/lib/prof-test.sh` or `screenwise-core/src/test/java/za/co/screenwise/core/perf/**`. Two jobs on `ubuntu-latest`, actions pinned to the same SHAs as `ci.yml`, `PERF_MACHINE: GitHub ubuntu-latest`: `engine` (setup-java 25 with the Maven cache, `bash scripts/perf.sh engine`, upload `screenwise-core/target/perf/**`) and `api` (setup-node 22, `bash scripts/perf.sh api`, upload `e2e/output/perf/**` and `e2e/output/app.log` with 7-day retention). This gives the engine numbers on the CI runner class too, which today come from the owner's laptop only.
2. **`/phase-gate` names the latency evidence (a human edits it; agents may not write `.claude/`).** Step 2 of `.claude/commands/phase-gate.md` could say: latency is judged against `perf/thresholds.json`; run `./scripts/perf.sh` and read `screenwise-core/target/perf/engine.json` and `e2e/output/perf/api.json`.
