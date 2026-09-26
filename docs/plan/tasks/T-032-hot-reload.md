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

- [ ] Unit tests for the reload state machine and listener: notify, poll, failure, retry, reconnect with backoff, metrics recorded.
- [ ] `e2e/tests/api/reload.spec.ts` (skipped outside prof-test): the spec restarts the database (`docker compose -f docker-compose.test.yml restart postgres`), waits for readiness UP, makes a lexicon change through `sqlWrite` (an ACTIVE synthetic row plus a `lexicon_version` row) and polls `/v1/screen` until the new term is BLOCK under a higher lexicon version, asserting well under 5 minutes; `/actuator/info` shows the reload.
- [ ] p99 of `/v1/screen` during a rebuild is within budget on `e2e/load/p99.mjs`; numbers in the PR.
- [ ] Every `SKELETON` marker naming T-032 is removed; `./scripts/verify.sh` and `./scripts/e2e.sh` pass.

## Plan

## Follow-ups
