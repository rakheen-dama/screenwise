# Latency limits

`thresholds.json` holds the latency limits the service is held to (T-038). They are the latency evidence for a phase gate: `/phase-gate` gathers benchmark output, which is `screenwise-core/target/perf/engine.json` and `e2e/output/perf/api.json` after `./scripts/perf.sh`. Loosening a limit is a human's decision; tightening one is welcome.

| Key | Meaning | Checked by |
| --- | --- | --- |
| `engine.p99Millis` | Most each JMH benchmark's p99 may take, per operation (one group name). `screen` is the whole Tier 1 engine (Phase 1 exit: under 5 ms); the others are the stage budgets of `docs/design/14-stack-deployment.md` | `core.perf.PerfGate` |
| `engine.maxForkSpread` | How far apart the benchmark forks' medians may be, as a share of the smallest. Each fork is a fresh JVM, so this is "two runs differ by under 10%". Medians, because a few pauses of milliseconds among millions of operations of microseconds moved a fork's mean by 12% while the medians agreed within 4% | `core.perf.PerfGate` |
| `engine.forkSpreadFromMillis` | The spread is checked only for benchmarks whose median is at least this (1 µs). Below it a median is a dozen ticks of a coarse timer, and memory placement moved `coverage` (0.5 µs, lookups in 32 MB of arrays) 9 to 11% between forks: a tenth of a microsecond against a 1 ms limit. The whole engine, matching and normalisation are always checked | `core.perf.PerfGate` |
| `api.p50Millis`, `api.p99Millis` | Most each load phase's median and p99 may take, timed from when each request was due | `e2e/load/load.mjs` |
| `api.maxErrors` | Failed requests allowed over a run | `e2e/load/load.mjs` |
| `api.profile` | The load: design section 1's capacity target, 10 requests a second for three minutes, then 50 a second for one | `e2e/load/load.mjs` |

## Running

```bash
./scripts/perf.sh engine   # JMH over the reference data, about 4 minutes; screenwise-core/target/perf/
./scripts/perf.sh api      # starts prof-test, the whole profile, tears down, about 6 minutes; e2e/output/perf/
./scripts/perf.sh          # both
```

Neither runs in `verify.sh`. Every full `./scripts/e2e.sh` run, and so CI's `e2e` job, ends with the `burst` phase, so a change that fails requests at 50 a second, or exceeds the API's limits, fails the e2e gate. Set `PERF_MACHINE` to label the results with the machine they came from.

## Reference machines

- **CI runner** (`ubuntu-latest`: 2 vCPU AMD EPYC 7763, 8 GiB, as `load.mjs` printed it on 2026-09-30): the gating reference for the API. The load generator shares the runner with the stack, so its numbers are pessimistic.
- **The owner's laptop**: where the engine numbers in `PROGRESS.md` and design 14 were taken.

Numbers from both are in `docs/design/14-stack-deployment.md`.
