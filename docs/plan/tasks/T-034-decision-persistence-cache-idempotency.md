---
id: T-034
title: Decision writer durability decision, cache invalidation and idempotency
phase: 1
status: todo
owner: agent
model: fable
depends_on: [T-012, T-032]
human_gate: false
design_refs: [docs/design/03-api.md, docs/design/04-tier1-pipeline.md, docs/design/14-stack-deployment.md]
---

## Goal

The skeleton writer (T-011) is an in-memory queue. Decide what happens to decisions when the process dies or the database is down, and make repeats consistent.

## Scope

- ADR: in-memory queue with back-pressure versus local durable spill versus an external queue. Implement the chosen option.
- Caffeine decision cache keyed on normalised text, profile and versions; invalidated on version change; hit-rate metric.
- Idempotency on `clientRef` plus normalised text, scoped to the client.
- Metrics for queue depth, write lag and drops, exposed in the runbook.

## Acceptance criteria

- [ ] Unit tests: cache invalidation on version change, idempotent replay returns the same decision id, defined behaviour at queue capacity.
- [ ] Playwright spec: the e2e script pauses the Postgres container (`docker compose -p prof-test pause postgres`); `/v1/screen` p99 stays within budget and no request fails; after unpause, decisions land.
- [ ] ADR accepted.

## Plan

## Follow-ups
