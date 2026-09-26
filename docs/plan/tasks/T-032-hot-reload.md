---
id: T-032
title: "Hot reload hardening: backoff, metrics, pool sizing, reload after a database restart"
phase: 1
status: in_progress
owner: agent
model: fable
depends_on: [T-015]
human_gate: false
design_refs: [docs/adr/0003-in-process-first-call.md, docs/design/14-stack-deployment.md]
---

## Goal

The skeleton reload (T-011) works on the happy path and survives a lost listener connection. Make it survive the unhappy ones without hurting latency, and prove the Phase 1 exit criterion: a lexicon change is live on a running instance within 5 minutes, without a restart, after the database itself has been restarted.

## Scope

**Delivered by the skeleton (T-011):** `VersionListener` holds one pooled connection, reconnects after a fixed delay on any error and re-checks after every (re)connect; a 60-second version poll as the fallback; `SnapshotReloader` as a state machine (a failed check or build keeps the old snapshot, reports DEGRADED with the exception class, retries on every check, clears itself on success), unit-tested; one background thread for every reload; the `snapshot` readiness indicator with state and last failure; versions and `loadedAt` in `/actuator/info`; an atomic swap, so no request ever sees a half-built snapshot (T-010 concurrency test). The console feedback-loop spec already shows a change live within 10 seconds on a healthy stack (T-013).

**Remaining:**

- Bounded exponential backoff with jitter for the listener's reconnect; decide whether a failed rebuild also backs off or keeps the poll cadence, and say why.
- Metrics: reloads, failures, last reload duration, snapshot age, listener reconnects; last error class and last reload duration in `/actuator/info`.
- Pool sizing (from T-011 follow-up 4): the listener holds one of Hikari's connections for life. Set the pool size explicitly in `application.yml` with a comment that accounts for the listener, the writer, health checks and the console, and log the pool size at start-up.
- Missed notifications: the poll and the post-reconnect check already cover them; test both paths.
- Change detection covers policy versions once T-043 lands (whichever lands second extends the check).
- Reload under load: p99 during a rebuild measured with `e2e/load/p99.mjs`.
- Runbook section: what DEGRADED means and what to do.

## Out of scope

- Durability of decisions (T-034), policy-profile loading (T-043).

Note: `sqlWrite` (a write-capable `e2e/tests/fixtures.ts` helper) is created by T-030. If T-030 has not merged yet, add it here in the same form and let T-030 reuse it.

## Acceptance criteria

- [x] Unit tests for the reload state machine and listener: notify, poll, failure, retry, reconnect with backoff, metrics recorded. (`SnapshotReloaderTest`, `VersionListenerTest`, `SnapshotRefreshTest`, `BackoffTest`, `SnapshotStatusReportingTest`)
- [x] `e2e/tests/api/reload.spec.ts` (skipped outside prof-test): the spec restarts the database (`docker compose -f docker-compose.test.yml restart --no-deps postgres`; without `--no-deps` compose restarts the app too), waits for readiness UP, makes a lexicon change through `sqlWrite` (an ACTIVE synthetic row plus a `lexicon_version` row) and polls `/v1/screen` until the new term is BLOCK under a higher lexicon version, asserting well under 5 minutes (the whole spec ran in 4.9 s); `/actuator/info` shows the reload and an unchanged `loadedAt` before the write proves the app was not restarted.
- [x] p99 of `/v1/screen` during a rebuild is within budget on `e2e/load/p99.mjs`; numbers in the PR. (baseline p99 6.25 ms; with a `lexicon_version` row inserted every second for 40 s, 42 reloads, p99 5.11 ms, max 9.62 ms)
- [x] Every `SKELETON` marker naming T-032 is removed; `./scripts/verify.sh` and `./scripts/e2e.sh` pass.

## Plan

Challenged by the `architect` subagent; its changes: the listener gets a dedicated non-pooled connection (a checked-out Hikari connection is invisible to `max-lifetime` and inherits the 30 s `connection-timeout` on every reconnect) with a `SELECT 1` keepalive per poll interval (a half-open socket never returns a notification); reload failures are counted with a `stage` tag (check, load, build) and the duration timer records successful rebuilds only; a `check.age` gauge and `lastCheckedAt` are what to alert on, since `age` only says when the lexicon last changed; `lastFailure` stays in health (details hidden outside e2e) and out of the public info endpoint until T-036 authenticates it; queued checks coalesce; the compose restart takes `--no-deps` (compose restarts dependants otherwise, and the spec would prove nothing) and the spec asserts `loadedAt` is unchanged; the spec keeps its name and no ordering, ending with the stack healthy; metric names go to `docs/runbook/metrics.md`. Rebuilds still get no backoff, with the reasoning corrected: a check against a dead database costs the reload thread up to `connection-timeout`, bounded to one poll plus one post-reconnect check per backoff period. The paragraphs below are the draft the architect challenged; where they differ from this summary, the summary and the code are right.


**Listener backoff.** New package-private `Backoff(initial, max, RandomGenerator)` in `screening`: bounded exponential (doubling from `initial` to `max`) with equal jitter (half the delay fixed, half random), `nextDelay()` advances, `reset()` returns to `initial`. `VersionListener` takes a `Backoff` instead of a fixed delay, resets it once `LISTEN` succeeds, and counts `screenwise.snapshot.listener.reconnects`. `SnapshotProperties` gains `reconnect-max-delay` (default 60s, must be at least `reconnect-delay`); `reconnect-delay` (5s) stays the first wait. With the poll at 60s, a cap of 60s means the listener never waits longer than the fallback.

**Rebuild backoff: none, on purpose.** A failed check or rebuild keeps retrying at the poll cadence and on every notification. A failure is either the database being away (the version check fails in milliseconds, so retrying costs nothing) or a bad row (which a retry cannot fix, but a curator's next activation sends a notification that must be tried at once, and one load a minute is cheap). Backing off would only delay the moment a repaired lexicon goes live. The listener's own backoff bounds the post-reconnect checks. Said in `SnapshotReloader`'s Javadoc and the runbook.

**Metrics** (`MeterRegistry` into `SnapshotReloader` and `VersionListener`): `screenwise.snapshot.reloads` counter tagged `result=success|failure`; `screenwise.snapshot.reload.duration` timer (check plus load plus build plus swap); `screenwise.snapshot.age` gauge in seconds since `loadedAt`; `screenwise.snapshot.lexicon.version` gauge; `screenwise.snapshot.listener.reconnects` counter. `Status` gains `lastReloadDuration`; `/actuator/info` gains `lastFailure` and `lastReloadDuration` under `screenwise.snapshot`. Metric names go into `docs/runbook/operations.md` for T-037's `metrics.md` to gather.

**Pool sizing.** `spring.datasource.hikari.maximum-pool-size: 10` set explicitly in `application.yml` with the accounting: 1 held for life by the listener, 1 by the decision writer's batches, 1 by health checks (`db-extensions`, readiness), the rest for the console, decision lookups and the reload's repeatable-read transaction. `SnapshotRefresh.start` logs the pool size and the listener's share at INFO (through `HikariDataSource` when that is the type; a plain line otherwise, so unit tests with a mocked `DataSource` still pass).

**Missed notifications.** The poll path is `SnapshotRefreshTest`; the post-reconnect check gains a `VersionListenerTest` case where `getNotifications` throws mid-listen, the listener reconnects after a backoff and checks again, the reconnect counter reads 1 and the backoff was reset by the successful connect. `BackoffTest` proves the sequence, the cap, the jitter bounds and the reset with a seeded random.

**Policy versions.** T-043 has not landed; its task file already says it extends this check. Nothing to do here beyond the note.

**e2e.** `fixtures.ts` gains `sqlWrite` (same shape as `sql()`, no read-only option; T-030 reuses it) and `restartProfTestPostgres()` (`docker compose -f <repo>/docker-compose.test.yml restart postgres`, the file resolved from the fixtures file's URL). `docker-compose.test.yml` moves the database from `tmpfs` to a named volume: a probe showed `docker compose restart postgres` empties a tmpfs, which would re-initialise the database under a running app; `scripts/e2e.sh` already runs `down --volumes` before and after, so every run still starts fresh. `e2e/tests/api/reload.spec.ts` (`@reload`, skipped outside prof-test): note the versions from `/actuator/info`; restart postgres; assert `/v1/screen` keeps answering meanwhile; poll readiness until UP; `sqlWrite` an ACTIVE synthetic `LEX-zz-9001` (`zzreloadterm`, PROFANITY, HIGH) plus a `lexicon_version` row at max+1; poll `/v1/screen` until `zzreloadterm gathering` is BLOCK with a higher `versions.lexicon`, with a 120s cap against the 5-minute criterion, recording the elapsed time; `/actuator/info` then shows the new version, state CURRENT and a `lastReloadDuration`. It runs last among the API specs (a restart disturbs the others), so the file is named to sort last and carries a comment.

**p99 under rebuild.** By hand with `KEEP_STACK=1 ./scripts/e2e.sh --grep @smoke`: a shell loop bumps `lexicon_version` every second through `sqlWrite`'s psql line while `node e2e/load/p99.mjs` runs; numbers in the PR and `PROGRESS.md`.

**Runbook.** `docs/runbook/operations.md` (T-039 extends it): the reload states, what DEGRADED means (old snapshot still serving, the failure class in health and info), what to do (check the database, check the last activation's rows, watch `screenwise.snapshot.age`), the metrics, and the pool accounting.

**Tests to write first:** `BackoffTest`; `VersionListenerTest` (mid-listen failure, reconnect counter, backoff reset, growing delays); `SnapshotReloaderTest` (counters and timer on success and on each failure kind, `lastReloadDuration`, age gauge); `SnapshotStatusReportingTest` (info shows `lastFailure` and `lastReloadDuration`); `SnapshotPropertiesTest` (max delay below the initial rejected); `SnapshotRefreshTest` (pool size logged: assert on the log through the existing pattern if there is one, else skip the assertion and keep the line).

**Risks:** the named volume slows the stack start a little on macOS; Awaitility-based listener tests must use short backoffs (10 to 20 ms) to stay fast; the restart spec adds about 15 s to the e2e run.

## Follow-ups

- **T-043:** the change check compares one `long`; when policy versions join it, `SnapshotSource.currentVersion()` becomes a tuple and `screenwise.snapshot.lexicon.version` keeps its meaning. The listener's channel already carries every `lexicon_version` insert; T-043's trigger on `policy_profile` notifies the same channel.
- **T-037:** `docs/runbook/metrics.md` now exists with every registered metric; `/actuator/prometheus` is 404 on prof-test because no Prometheus registry is on the classpath although the e2e profile exposes it (`management.endpoints.web.exposure.include`). T-037 adds the dependency and the registry-versus-document test.
- **T-034:** the pool comment in `application.yml` leaves Hikari's `connection-timeout` at its 30 s default for T-034 to decide with the writer's paused-database spec; readiness (`db-extensions`) also waits that long after a restart.
- **T-036:** `lastFailure` (an exception class) stays out of `/actuator/info` until the endpoint is authenticated; add it there then.
- **T-030 / T-034:** `sqlWrite` and `composeTest` in `e2e/tests/fixtures.ts` are the shared helpers those specs use (`pause`/`unpause` through `composeTest`).
