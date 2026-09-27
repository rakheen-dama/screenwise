---
id: T-034
title: Decision writer durability decision, result cache and idempotency
phase: 1
status: done
owner: agent
model: fable
depends_on: [T-032]
human_gate: true
design_refs: [docs/design/03-api.md, docs/design/04-tier1-pipeline.md, docs/design/14-stack-deployment.md, docs/adr/0003-in-process-first-call.md]
---

## Goal

The skeleton writer (T-011) is an in-memory queue that drops on overflow and on a failed batch. Decide what happens to decisions when the process dies or the database is down, close the orphan problem that decision leaves, and make repeats consistent.

## Scope

**Delivered by the skeleton (T-011, T-012):** `DecisionWriter` with a bounded queue, batch inserts, defined drop behaviour (`queue_full`, `write_failed`, `stopped`, counted), metrics for depth, lag and written, a drain on stop, and a pending map that `DecisionLookup` and `DeepReviewService` read before the row lands; `clientRef` validated (at most 128 code points) but neither stored nor used (from T-012 follow-up 3); `ScreeningResult.normalisedText` ready as a cache key.

**Remaining:**

- ADR (next free number): in-memory queue with back-pressure versus a local durable spill versus an external queue. Inputs: the volume assumptions in section 2 of `01-scope-requirements.md` (about 1,000 requests a day at launch; 10 requests/s sustained, 50/s bursts as the capacity target), the cost of losing audit records, and the orphan problem (from T-012 follow-up 7): if the writer drops a decision that was deep-reviewed from the pending map, `deep_review` and `review_queue_item` rows point at a decision that was never stored. The chosen option must close it (for example: deep review and appeal force the pending decision to be written first, or readers tolerate orphans and say so). Implement the option.
- Update the sentence in `docs/design/14-stack-deployment.md` that promises "a durable queue in front" to match the decision.
- Retries with backoff for a failed batch (today the batch is dropped).
- Result cache (Caffeine, Boot BOM; a new runtime dependency, explained in the PR) keyed on normalised text, policy profile and versions, holding the engine result. Recommended semantics, to be confirmed in the ADR and written into `03-api.md` and section 5.5: a cache hit still creates a new decision id and row; only `clientRef` idempotency returns an existing decision. The queue, the console specs and the audit trail rely on one decision per call, and the design's consistency goal is met because the versions are part of the key. Old entries become unreachable on a version change; bound the size; hit-rate metric.
- Idempotency: the same client, `clientRef` and normalised text return the same decision id. Needs a `decision.client_ref` column and a unique index in a new migration, and a short-lived in-memory map for the window before the row lands.
- `GET /v1/decisions/{id}` for a stored decision while the database is unreachable answers 503 problem details, never 404.
- ArchUnit rule with a fixture: the request path (`ScreenController`, `ScreeningService` and what they use) never depends on `java.sql`, `javax.sql`, `org.springframework.jdbc` or `SnapshotSource`. `SnapshotReloader` lives in the same package and does use `SnapshotSource`, so scope the rule to the request-path classes or move the reloader; say which.
- Metrics for queue depth, write lag, drops, retries and cache hit rate listed in `docs/runbook/metrics.md` (create it if T-037 has not).

## Out of scope

- Durability of the LLM tier's outputs (Phase 2), the exemplar cache (Phase 3).

## Acceptance criteria

- [x] Unit tests: cache entries are unreachable after a version change; an idempotent replay returns the same decision id and a different text with the same `clientRef` does not; defined behaviour at queue capacity; a failed batch is retried with backoff; the orphan case from T-012 follow-up 7 cannot happen. (`ResultCacheTest` lexicon, model and policy versions; `ScreeningServiceTest` replay, other text, 503 at capacity; `DecisionIdsTest`; `DecisionWriterTest` capacity, retry with backoff, bad-row split, stop deadline; `DeepReviewServiceTest.aDecisionNotYetStoredIs503AndNothingIsRecorded...`, `DecisionLookupTest.findStored*`)
- [x] `e2e/tests/api/writer.spec.ts` (skipped outside prof-test): the spec pauses the database (`docker compose -f docker-compose.test.yml pause postgres`); `/v1/screen` p99 stays within budget over a run of `e2e/load/p99.mjs` and no request fails; `GET /v1/decisions/{id}` of an already stored decision is 503; after unpause, the decisions land (polled with `sql`).
- [x] `e2e/tests/api/screen.spec.ts`: the same `clientRef` and text twice returns the same `decisionId`; a repeated text without `clientRef` returns a new one with the same verdict and versions.
- [ ] The ADR is accepted by a human (the gate); `docs/design/14-stack-deployment.md`, `03-api.md` and section 5.5 are updated. (Agent part done: ADR 0011 proposed, docs updated, inbox item raised. Open until the owner answers it and merges.)
- [x] The request-path ArchUnit rule has a fixture that proves it fails. (`ArchitectureRulesTest.requestPathRuleRejectsJdbcTwoHopsAwayAndTheSnapshotSource`)
- [x] Every `SKELETON` marker naming T-034 is removed; `./scripts/verify.sh` and `./scripts/e2e.sh` pass.

## Plan

Human gate: ADR 0011 goes in as **Proposed** with the implementation, an inbox item asks for acceptance, and the PR is titled `[HUMAN GATE]` (T-036's pattern). The recommended option keeps every architecture rule as it is, so no rule changes before approval.

**ADR 0011, recommended: in-memory queue with back-pressure** (not a local spill, not an external queue).
- At launch volume (about 1,000 a day) and capacity target (10/s sustained), a 10,000 queue holds about 17 minutes of a database outage at full load and days at launch load. A disk spill in a container is lost with the container anyway; an external queue is new infrastructure for 10 writes a second.
- **Retries:** a batch that fails with a transient data-access error (connection, timeout, resource failure) stays at the head and is retried with capped exponential backoff for as long as the writer runs. A non-transient failure is retried one decision at a time, and only the decisions that fail on their own are dropped (`reason=write_failed`), so one bad row cannot block the queue. Retries are counted.
- **At capacity:** `/v1/screen` answers 503 with `Retry-After`, rather than answering without a record. While the process lives, no decision is answered and then lost. Loss remains possible only on process death (the queued decisions) or a stop that outlasts the drain wait (`reason=stopped`). This is the call for the human: availability during a long outage versus completeness of the audit trail.
- **Orphans (T-012 FU7):** deep review waits for the pending decision's row to commit (`DecisionWriter.awaitWritten`, bounded; 503 if the database does not take it in time) before it records anything. A pending decision is never dropped any more except on process death, and no review row can precede its decision row.
- **Timeouts:** a paused or partitioned database must fail, not hang: Hikari `connection-timeout` and `validation-timeout` in seconds, and a pgjdbc `socketTimeout` on the pool only (the version listener connects outside it).

**Result cache (Caffeine, Boot BOM).** Keyed on the **original** text, text type, locale hint, profile, owner claims and the three versions; the value is the engine's `ScreeningResult`. The original text rather than the normalised one: signals carry spans into the original text, so a result cached for `ZZ Club` would store wrong evidence for `zz club`. Section 5.5 is updated to say so. A hit still makes a new decision id and row. The cache is bounded by size and by a short expire-after-write, so screened text does not linger in memory. Hit-rate metric through Micrometer's Caffeine binder.

**Idempotency without a database read.** With a `clientRef`, the decision id is derived rather than random: a SHA-256 over the client, `clientRef`, normalised text, text type, profile, locale and the three versions, stamped as a version 8 UUID. Every instance, before or after a restart, gives a replay the same id and, the engine being deterministic, the same answer. The writer inserts such a decision only if no decision has that id: `pg_advisory_xact_lock` on the id, then `insert ... where not exists`, with ids sorted in the batch against deadlock. The first stored row wins. A new migration adds `decision.client_ref`; a unique index cannot do the job on a table partitioned by month (a unique index must include `created_at`), which is why the lock takes its place. The ADR says so. On the same instance, a replay whose first decision is still pending is not queued twice. Semantics: the same `clientRef` and normalised text under the same versions give the same id; after a version change, or with other text, a new decision.

**Other:**
- `GET /v1/decisions/{id}` maps a data-access failure to 503 problem details.
- An ArchUnit rule: `ScreenController` and `ScreeningService`, transitively, never depend on `java.sql`, `javax.sql`, `org.springframework.jdbc` or `SnapshotSource`. The rule is scoped to those classes; the reloader stays where it is. A fixture proves the rule fails.
- Metrics listed in `docs/runbook/metrics.md`.
- Docs: `03-api.md` (idempotency, cache, 503), 5.5, 14 (the "durable queue" sentence), and a pointer on ADR 0003's queue sentence.

**Tests.**
- Unit, writer: retry with backoff on a transient failure; a non-transient batch split so only the bad decision drops; behaviour at capacity; `awaitWritten`; dedup of a pending id.
- Unit, idempotency and cache: derived-id stability and sensitivity; cache unreachable after a version change; a hit still gives a new id.
- Unit: lookup 503; deep review waits and returns 503 on timeout.
- e2e: `writer.spec.ts` (pause Postgres, p99 run, GET 503, rows land after unpause) and the idempotency cases in `screen.spec.ts`.

**Risks.**
- The advisory lock is new SQL on the write path (a unit test covers the SQL shape; e2e proves it).
- A socket timeout must outlast the longest legitimate pool query; the retention job batches.
- Pausing the database in e2e affects other specs, so `writer.spec.ts` runs serially and unpauses in `finally`.

## Follow-ups

1. **Inbox answers** (ADR 0011 item): if the owner picks answer-and-drop (2B), remove the 503 in `ScreeningService` and say so in 03-api; if 3B, remove `ResultCache` and the Caffeine dependency; if 4B, retention clears `decision.client_ref` with `original_text`.
2. **T-038:** `e2e/load/p99.mjs` repeats one text, so after the first call it measures the result cache, not the engine. Give it a set of varied synthetic names, or a flag for them.
3. **Outage logging:** every API read that meets an unreachable database logs one WARN line. Count it in a metric and rate-limit the line.
4. **Migrations and the socket timeout:** Flyway runs through the pool, so a migration statement longer than 15 s fails. The first such migration needs its own data source or a raised timeout (`application.yml` says so).
5. **Known limitation, recorded in ADR 0011:** a decision still pending on one instance is 404 on another until its row lands. Revisit if clients poll a load-balanced endpoint immediately after screening.
6. **Derived ids and wider log access:** if trace or log readers ever see more than database readers, key `DecisionIds` with a secret (HMAC; ADR 0011 consequences).
