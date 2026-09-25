# screenwise-core rules

- Pure Java. No Spring, no JDBC, no HTTP, no file I/O outside explicit loader classes that take a `Reader` or `InputStream`.
- Deterministic and thread-safe. Engine state lives in immutable snapshots that are swapped atomically; never mutate shared state.
- No new runtime dependency without an ADR. Core is JDK only: confusable folding uses a generated table, not ICU4J (ADR 0009, T-020), and an ArchUnit allowlist enforces it. JSpecify is `provided` scope (compile-time nullness annotations only); keep it that way.
- Normalisation (`normalise`): the primary candidate is the canonical form (`CaseFold`) and is what terms, names and vocabulary are indexed through; every derived candidate is canonicalised again, so each candidate is its own primary. A word made of digits alone is never leet-folded (the rule is applied per candidate, so a number joined to a word in a separator candidate folds with it). `Words` belongs to T-024; the confusable table is regenerated with `scripts/confusables.py`, never edited by hand.
- Packages: stages (`normalise`, `match`, `vocab`, `policy`) depend on the contract types in `engine`; orchestration (`ScreeningEngine`, `EngineSnapshot`, `SnapshotBuilder`) lives in the root package and depends on the stages. Never the other way: an ArchUnit rule keeps packages free of cycles.
- Every package gets a `package-info.java` with `@NullMarked`; `CoreArchitectureTest` fails without it.
- Hot-path code must not allocate carelessly: no regex compilation, no stream pipelines, no boxing inside per-character loops.
- Tests use synthetic tokens from the test fixtures (for example `zzbadword`, `zzslur`). Never put real offensive terms in Java sources or tests. See `docs/standards/sensitive-content.md`.
- Coverage gate here is 90% line, 85% branch. Property tests (a law checked over many inputs) are welcome for normalisation and matching, written in plain JUnit; there is no property-testing library (see `docs/standards/testing-strategy.md`).
