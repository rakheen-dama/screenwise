---
id: T-034
title: Decision writer durability decision, result cache and idempotency
phase: 1
status: in_progress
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

- [ ] Unit tests: cache entries are unreachable after a version change; an idempotent replay returns the same decision id and a different text with the same `clientRef` does not; defined behaviour at queue capacity; a failed batch is retried with backoff; the orphan case from T-012 follow-up 7 cannot happen.
- [ ] `e2e/tests/api/writer.spec.ts` (skipped outside prof-test): the spec pauses the database (`docker compose -f docker-compose.test.yml pause postgres`); `/v1/screen` p99 stays within budget over a run of `e2e/load/p99.mjs` and no request fails; `GET /v1/decisions/{id}` of an already stored decision is 503; after unpause, the decisions land (polled with `sql`).
- [ ] `e2e/tests/api/screen.spec.ts`: the same `clientRef` and text twice returns the same `decisionId`; a repeated text without `clientRef` returns a new one with the same verdict and versions.
- [ ] The ADR is accepted by a human (the gate); `docs/design/14-stack-deployment.md`, `03-api.md` and section 5.5 are updated.
- [ ] The request-path ArchUnit rule has a fixture that proves it fails.
- [ ] Every `SKELETON` marker naming T-034 is removed; `./scripts/verify.sh` and `./scripts/e2e.sh` pass.

## Plan

## Follow-ups
