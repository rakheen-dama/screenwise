---
id: T-022
title: Hot reload of snapshots through Postgres LISTEN/NOTIFY
phase: 1
status: todo
owner: agent
model: fable
depends_on: [T-021]
human_gate: false
design_refs: [docs/adr/0003-in-process-first-call.md, docs/design/14-stack-deployment.md]
---

## Goal

A lexicon, restricted-name or policy change becomes live on every running instance within minutes, without restart and without hurting latency.

## Scope

- Version bump publishes `NOTIFY`; a dedicated listener connection triggers a rebuild off the request threads; swap only after a successful build.
- Fallback poll of the version table in case a notification is missed; reconnect with backoff.
- A failed rebuild keeps the old snapshot, raises a metric and a health warning.
- Decision-cache invalidation hook for T-024.

## Acceptance criteria

- [ ] Integration test: change data, see the new version serving within the configured window.
- [ ] Rebuild failure keeps serving the old version and surfaces in health and metrics.
- [ ] Listener survives a database restart (Testcontainers pause or restart).
- [ ] p99 during a rebuild stays within budget in a load test of modest size; numbers in the PR.

## Plan

## Follow-ups
