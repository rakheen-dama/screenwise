---
id: T-011
title: "Skeleton 2 of 6: schema, snapshot loading, hot reload and async decision writer"
phase: 1
status: done
owner: agent
model: fable
depends_on: [T-006, T-010]
human_gate: false
design_refs: [docs/design/10-data-model.md, docs/adr/0003-in-process-first-call.md, docs/adr/0007-unit-tests-plus-e2e-stack.md]
---

## Goal

Postgres becomes the source of the snapshot and the sink for decisions, with the two mechanisms that define the runtime already in place: `LISTEN/NOTIFY` hot reload and the asynchronous decision writer.

## Scope

- Flyway, Spring JDBC (`JdbcClient`) and the Postgres driver. `V202609240001__extensions.sql` (`CREATE EXTENSION IF NOT EXISTS pg_trgm; CREATE EXTENSION IF NOT EXISTS vector;`), then the tables from `docs/design/10-data-model.md` for Phases 1 and 2 (`deep_review`, `human_review`, `review_queue_item`, `exemplar` included, minimal columns) so later tasks add columns rather than tables. `decision` partitioned by month with a function that creates the current and next partition, called at start-up.
- Repositories with explicit SQL; every tenant query takes `client_id`.
- Start-up: import `data/examples` when the property `screenwise.seed.path` is set (the `e2e` profile sets it), bump `lexicon_version`, build the snapshot, fail fast if the data is invalid.
- Hot reload: a listener connection on channel `screenwise_versions`; a version bump `NOTIFY`s; rebuild off the request threads; swap on success; keep the old snapshot and mark health degraded on failure. A 60-second poll as a fallback.
- Async writer: bounded in-memory queue, batch inserts, metrics for depth and lag, defined behaviour when full (documented; ADR in T-034 decides durability).
- Readiness: snapshot loaded and extensions present.

## Acceptance criteria

- [x] Unit tests cover the snapshot loader mapping, the writer's batching and full-queue behaviour, and the reload state machine (with the database access behind an interface).
- [x] With `prof-test` up: the app starts from an empty database, migrates, seeds, and `/actuator/health` is UP with the snapshot versions in `/actuator/info`. (Proven by the e2e smoke test in T-014.) Also run on 2026-09-25 from this branch: `docker compose -f docker-compose.test.yml up --build --wait`, then `smoke.spec.ts` 3/3 passed from a scratch copy of `e2e/` (no lockfile until T-014).
- [x] `./scripts/verify.sh` passes; Flyway migrations follow the naming rule.

## Plan

Feature packages (package-private internals, ArchUnit rule unchanged):

- `lexicon` owns the data tables and the seed.
  - Public: `SnapshotSource` (interface: `currentVersion()`, `load()` returning `SnapshotData` = version + lexicon entries + restricted names + vocabularies, read in one REPEATABLE READ read-only transaction so version and rows agree), `SeedImport` (runs the start-up seed when `screenwise.seed.path` is set).
  - Internal: `JdbcSnapshotSource`, pure `SnapshotRows` mapping (raw row records to `LexiconEntry`, `RestrictedName`, `BenignVocabulary`; bad enum values throw `SnapshotLoadException`), `SeedStore` interface + `JdbcSeedStore` (upserts by id, one `lexicon_version` row per import under a table lock, one transaction).
  - Seed path is a data root: files classified by `DataFileKind` on their path relative to it; only LEXICON, RESTRICTED_NAMES, BENIGN_VOCABULARY are imported (ACTIVE rows via the T-004 `load` methods). Whole tree validated with `DataSetValidator` first; any problem fails start-up before a write. prof-test mounts `data/examples` at `/seed/examples`.
- `screening` owns the engine bean and its freshness.
  - `EngineConfiguration`: `@Bean ScreeningEngine` = seed (if configured), then `SnapshotSource.load()` into `SnapshotBuilder`; any failure stops start-up.
  - `SnapshotReloader` (state machine, no threads): `reloadIfChanged()` compares `currentVersion()` with the loaded one; builds and swaps on change; on failure keeps the old snapshot and goes DEGRADED with the exception class; a later successful check clears it. `synchronized`, so notify and poll never build twice at once.
  - `SnapshotRefresh` (`SmartLifecycle`): one-thread scheduler runs the 60 s poll (`screenwise.snapshot.poll-interval`) and every reload; `VersionListener` holds one connection doing `LISTEN screenwise_versions` and hands notifications to that thread; on error it reconnects after a fixed delay (backoff is T-032).
  - `SnapshotHealthIndicator` (`snapshot`, in the readiness group): UP with versions once loaded; state DEGRADED is a detail, not DOWN, because every instance fails the same bad data and DOWN would take the whole service out while the old snapshot is still valid. `SnapshotInfoContributor`: `screenwise.versions.{lexicon,model,policy}` and reload state in `/actuator/info`.
  - Policy profiles stay the built-in default in the snapshot: `// SKELETON: completed by T-025`.
- `decision` owns the decision tables and the writer.
  - Public: `DecisionRecord` (redacting `toString`), `DecisionWriter` (`SmartLifecycle`): `submit` offers to a bounded `ArrayBlockingQueue` and never blocks; when full the record is dropped and counted (`screenwise.decisions.dropped{reason=queue_full}`), `submit` returns false. One drain thread takes a batch (up to `batch-size`) and inserts it; a failed batch is dropped and counted (`reason=write_failed`); T-034 decides durability. Gauge `screenwise.decisions.queue.depth`, timer `screenwise.decisions.write.lag` (enqueue to commit), counter `screenwise.decisions.written`. Stop drains what is queued. Start ensures the current and next `decision` partitions.
  - Internal: `DecisionRepository` + `JdbcDecisionRepository` (batch insert of `decision` and `decision_signal`; row parameters built by a pure function that a unit test checks carries `client_id`).
- Migrations (`V<yyyyMMddHHmm>__<what>.sql`, one concern each): `V202609240001__extensions`, lexicon tables + initial `lexicon_version` 1 (empty data set, so an unseeded database starts) + NOTIFY trigger on `lexicon_version` insert, `policy_profile`, `audit_log`, `decision` (partitioned by month) + `ensure_decision_partitions(date)` + `decision_signal`, review tables (`deep_review`, `human_review`, `review_queue_item`, `exemplar`). Minimal columns and constraints; T-030 hardens.
- Dependencies: `spring-boot-starter-flyway` and `flyway-database-postgresql` (BOM-managed); `postgresql` moves from runtime to compile scope for `PGConnection`.

Tests (unit, fakes behind interfaces): `SnapshotRowsTest`, `SnapshotReloaderTest` (unchanged version, newer version swaps, build failure keeps old + DEGRADED, recovery, version-check failure), `DecisionWriterTest` (batching, full queue, failed write, metrics, background drain with Awaitility, stop drains), `DecisionRowsTest` (client_id passed), `SeedImportTest` (@TempDir: classification, invalid data writes nothing, one version bump), health/info tests, `MigrationNamingTest`. E2E: un-fixme the `/actuator/info` smoke test (runs from T-014). Manual check against `prof-dev`: start, migrate, seed, info shows versions, a version insert reloads.

Architect review (2026-09-25) folded in: `DecisionRecord` carries the id and `created_at` the caller chose (the API returns the id before the row exists; `created_at` is the partition key); the reloader records the version `load()` returned, not the one the check saw; `drainOnce()` is the synchronous unit under test; the listener polls `getNotifications` with a short timeout and closes its connection on any error; `snapshot` joins the readiness group; `submit` stays the one entry point so T-012 can add its pending map there. Inbox note: should an empty lexicon fail readiness in production?

Risks: Flyway ordering before the engine bean (Boot orders JDBC beans after Flyway); Hikari connection held by the listener (one of the pool); a month rollover beyond next month before T-030 schedules partitions; start-up seed on every boot bumps the version each time (acceptable for the skeleton; T-031 makes it idempotent).

## Follow-ups

- T-036: `/actuator/info` is public in the default profile and shows the lexicon version and when it loaded; put actuator behind authentication or a management port (security review NIT 1).
- T-030: extend the retention job to `normalised_text` if the inbox answer says so; partition scheduling (a DEFAULT partition as a safety net is an option, detached before attaching a month).
- T-031: the start-up seed bumps the version on every boot; the importer should be idempotent. Empty-lexicon readiness follows the inbox answer.
- T-032: the listener holds one pooled connection for life; size the pool with that in mind; add backoff and reload metrics (SKELETON comments point there).
- T-033: app line coverage is 63% with the gate off; the uncovered code is almost all JDBC adapters proven by e2e. Decide there whether they are excluded from the gate or covered another way.
