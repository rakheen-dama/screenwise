---
id: T-024
title: Asynchronous decision persistence, decision cache and idempotency
phase: 1
status: todo
owner: agent
model: fable
depends_on: [T-022, T-023]
human_gate: false
design_refs: [docs/design/03-api.md, docs/design/04-tier1-pipeline.md, docs/design/14-stack-deployment.md]
---

## Goal

Store every decision without putting the database on the request path, and answer repeats instantly and consistently.

## Scope

- Decision ids generated in-process (time-ordered). Bounded durable hand-off to a writer (start simple: bounded in-memory queue with batch inserts and a spill or back-pressure policy; record the durability trade-off in an ADR).
- Caffeine decision cache keyed on normalised text, profile and versions; invalidated on version change.
- Idempotency on `clientRef` plus normalised text, scoped to the client.
- Metrics for queue depth, write lag, drops.

## Acceptance criteria

- [ ] Request latency unaffected when the database is slow or down (tested with a paused container); behaviour at queue capacity is defined and tested.
- [ ] Identical normalised text returns the same decision until versions change.
- [ ] Decisions and signals land in the right partition with versions recorded.
- [ ] ADR accepted or raised in the inbox for the durability choice.

## Plan

## Follow-ups
