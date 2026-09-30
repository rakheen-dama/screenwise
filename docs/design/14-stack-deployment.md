# 15. Technology stack and deployment

Java 25, Spring Boot 4, Maven and Postgres; the only addition outside that stack is a small offline Python pipeline for model training. Library versions must be checked for Spring Boot 4 compatibility at build time, and versions come from the Spring Boot BOM wherever it manages them. The one reason to override a version the BOM manages is a security advisory against what Boot ships; an override is a property in the parent POM, carries the advisory and the condition for removing it, and goes as soon as Boot catches up.

| Concern | Choice | Notes |
| --- | --- | --- |
| Runtime | Java 25, Spring Boot 4 | Virtual threads for the LLM tier's blocking calls |
| Build | Maven with the wrapper; two modules (ADR 0001) | |
| Database | Postgres with `pg_trgm` and `pgvector` | Monthly partitions on `decision` |
| Unicode and confusables | `java.text.Normalizer` for NFKD and NFC; ICU4J for confusable skeletons per code point and the default-ignorable property (ADR 0009) | Skeletons are never applied to ASCII or to whole strings |
| Multi-pattern matching | An Aho-Corasick library, or a small in-house double-array trie | Immutable automaton, swapped atomically on reload |
| Fuzzy matching | Code-point tries walked with bit-parallel edit-distance rows (optimal string alignment), HIGH and SEVERE terms only | Bounded to edit distance 1 or 2; section 5.2 |
| Model inference | ONNX Runtime for Java | n-gram model first; transformer later in the same slot |
| Caching | Caffeine | Decision cache and hot exemplars |
| LLM integration | Spring AI with the Anthropic provider, behind an interface (ADR 0005) | Structured output with schema validation |
| Hot reload | Postgres LISTEN/NOTIFY | Lexicon live within minutes of approval |
| Migrations | Flyway | Lexicon seed data managed separately from schema |
| Observability | Micrometer, OpenTelemetry | Per-tier latency and per-signal contribution |
| Training | Python: scikit-learn or fastText, Hugging Face for the transformer | Exports ONNX artefacts to object storage |
| Admin console | Thymeleaf and HTMX in the same app (ADR 0004) | Role-based access |
| CI | GitHub Actions | Build, tests, coverage, static analysis, data validation |

**Latency budget for the first call**

| Stage | Budget |
| --- | --- |
| Cache lookup | under 1 ms |
| Normalisation, all candidates | 1 ms |
| Restricted-name and lexicon matching | 1 to 2 ms |
| Benign coverage | under 1 ms |
| n-gram model | under 1 ms |
| Transformer model, when added | 10 to 20 ms on CPU |
| Similarity against in-memory exemplars | 2 to 5 ms |
| Policy evaluation and async decision write | 1 ms |

**Measured at the reference data size** (T-026, `EngineSnapshotScaleTest`): 50,000 lexicon entries (2,000 fuzzy), 1,000 restricted names and 2 million vocabulary tokens. One snapshot retains about 58 MB of heap (the vocabulary's arrays 32 MB) and builds in about 2.5 s. The whole Tier 1 engine, normalisation to verdict, takes about 0.2 ms mean and 0.3 ms p99 on a 100 code point name after warm-up, and under 1 ms p99 on the costliest input found (the 100 code points with the longest NFKD forms); the test holds the p99 of an ordinary name under 5 ms and the heap under 128 MB. A reload builds the next snapshot beside the current one, so an instance briefly holds two; screening goes on meanwhile, with a p99 of well under 1 ms and single pauses of tens of milliseconds (up to about 80 ms seen) while the build allocates. Figures are from a developer laptop and vary by run; `verify` writes each run's to `screenwise-core/target/measurements/`.

**Benchmarked under the capacity profile** (T-038; limits in `perf/thresholds.json`, how to run in `perf/README.md`). The engine is measured by JMH over 4,096 synthetic group names at the reference data size, one name per operation (`./scripts/perf.sh engine`); the API by `e2e/load/load.mjs` against prof-test at a fixed arrival rate, each request timed from when it was due (`./scripts/perf.sh api`). The reference machines are the CI runner class (`ubuntu-latest`), which gates the API, and the owner's laptop.

Engine, owner's laptop (macOS, JDK 25), per group name. The table shows the latest two of four runs, two forks each; the prose below covers all four:

| Benchmark | Budget (p99) | p50 | p99 | Forks' medians apart |
| --- | --- | --- | --- | --- |
| `normalise` | 1 ms | 2.3 µs | 9.2 to 9.5 µs | 3.5 to 3.7% |
| `match` (restricted names and lexicon) | 2 ms | 67 µs | 0.17 ms | 0.2% |
| `coverage` | 1 ms | 0.4 to 0.5 µs | 1.4 to 1.8 µs | 9 to 11% (not checked below 1 µs) |
| `policy` | 1 ms | 0.04 µs | 0.08 µs | 0% (not checked) |
| `screen`, the whole engine | 5 ms | 71 to 72 µs | 0.17 to 0.19 ms | 0.2 to 0.7% |

Matching is nearly all of the engine's time. The p99 is more than 25 times inside its limit. The worst single operations (10 to 27 ms) are collector and scheduler pauses, far rarer than one in a hundred. For the benchmarks at or above 1 µs (`normalise`, `match`, `screen`), medians repeat within 4% from fork to fork and from run to run. `coverage`, at 0.4 µs, moved 9 to 11% between forks and is reported, not checked. The whole engine's p99 repeats within 11% run to run (0.17 to 0.19 ms over four runs).

API, `POST /v1/screen` through the security chain on prof-test, CI's `ubuntu-latest` runner (2 vCPU AMD EPYC 7763, 8 GiB, shared by the load generator and the whole stack), 300 warm-up requests, then the whole profile with 4,800 distinct names (CI run 36646077105):

| Phase | Requests | p50 (limit 10 ms) | p95 | p99 (limit 50 ms) | max | Failed |
| --- | --- | --- | --- | --- | --- | --- |
| Sustained, 10 a second for 180 s | 1,800 | 4.1 ms | 5.7 ms | 7.7 ms | 20 ms | 0 |
| Burst, 50 a second for 60 s | 3,000 | 2.5 ms | 3.7 ms | 7.2 ms | 20 ms | 0 |

The burst is faster than the sustained phase because the JIT has warmed further by then. About 69% of the answers are REVIEW: prof-test's seed vocabulary is five words, so most invented words count as unknown. That is the vocabulary, not the engine; the first call does the same work either way. The API spends most of its 2.5 to 4 ms outside the engine, whose p50 is 0.07 ms on the laptop (a slower runner would not close a gap of that size): in token validation, HTTP and JSON (T-036 measured about 0.6 ms at p50 for verifying and parsing the token). Every full `./scripts/e2e.sh` run, and so every CI e2e job, repeats the burst and fails on a breach; the next such run (36647401807) measured p50 3.3 ms, p99 9.5 ms, max 36 ms, 0 failed of 3,000.

The decision row is written asynchronously after the response, so database latency never sits on the request path (ADR 0011). A bounded in-memory queue sits in front of the writes.

- A write that fails because the database is away is retried.
- When the queue is full, screening answers 503, so no answer lacks a record.
- What is queued is lost only if the process dies.
- Polling reads a decision from the queue until its row lands. Deep review waits for the row, so nothing is stored that points at a missing decision.

**Deployment.** The service is stateless apart from its in-memory structures, so it scales horizontally behind a load balancer. Hosting in an SA region keeps first-call data in the country. Two instances minimum; each loads lexicon and model versions at start and on notification.

The unit of deployment is one OCI image, configured by the environment, with profile `prod` (T-039). The load balancer terminates TLS and routes only the client API. Probes reach the instances directly. The console is not routed until Phase 2 brings OIDC login. Nothing depends on a particular host; the owner chooses the provider. `docs/runbook/deploy.md` is the procedure. `prof-staging` rehearses it on every full e2e run.
