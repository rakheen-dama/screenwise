# screenwise-core rules

- Pure Java. No Spring, no JDBC, no HTTP, no file I/O outside explicit loader classes that take a `Reader` or `InputStream`.
- Deterministic and thread-safe. Engine state lives in immutable snapshots that are swapped atomically; never mutate shared state.
- No new runtime dependency without an ADR. ICU4J is expected (T-020); anything else needs a reason. JSpecify is `provided` scope (compile-time nullness annotations only); keep it that way.
- Packages: stages (`normalise`, `match`, `vocab`, `policy`) depend on the contract types in `engine`; orchestration (`ScreeningEngine`, `EngineSnapshot`, `SnapshotBuilder`) lives in the root package and depends on the stages. Never the other way: an ArchUnit rule keeps packages free of cycles.
- Every package gets a `package-info.java` with `@NullMarked`; `CoreArchitectureTest` fails without it.
- Hot-path code must not allocate carelessly: no regex compilation, no stream pipelines, no boxing inside per-character loops.
- Tests use synthetic tokens from the test fixtures (for example `zzbadword`, `zzslur`). Never put real offensive terms in Java sources or tests. See `docs/standards/sensitive-content.md`.
- Coverage gate here is 90% line, 85% branch. Property tests (a law checked over many inputs) are welcome for normalisation and matching, written in plain JUnit; there is no property-testing library (see `docs/standards/testing-strategy.md`).
