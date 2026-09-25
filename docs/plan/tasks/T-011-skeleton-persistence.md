---
id: T-011
title: "Skeleton 2 of 6: schema, snapshot loading, hot reload and async decision writer"
phase: 1
status: in_progress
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

- [ ] Unit tests cover the snapshot loader mapping, the writer's batching and full-queue behaviour, and the reload state machine (with the database access behind an interface).
- [ ] With `prof-test` up: the app starts from an empty database, migrates, seeds, and `/actuator/health` is UP with the snapshot versions in `/actuator/info`. (Proven by the e2e smoke test in T-014.)
- [ ] `./scripts/verify.sh` passes; Flyway migrations follow the naming rule.

## Plan

## Follow-ups
