---
id: T-032
title: "Hot reload hardening: reconnect, backoff, degraded health, reload under load"
phase: 1
status: todo
owner: agent
model: fable
depends_on: [T-011, T-015]
human_gate: false
design_refs: [docs/adr/0003-in-process-first-call.md, docs/design/14-stack-deployment.md]
---

## Goal

The skeleton reload (T-011) works on the happy path. Make it survive the unhappy ones without hurting latency.

## Scope

- Listener reconnect with backoff after a database restart; missed notifications caught by the version poll.
- Failed rebuild keeps the old snapshot, raises a metric and a health warning, and retries.
- Reload while under load: no request sees a half-built snapshot; p99 during rebuild measured.
- Operator visibility: current versions, last reload time and last error in `/actuator/info`.

## Acceptance criteria

- [ ] Unit tests for the reload state machine: notify, poll, failure, retry, reconnect.
- [ ] Playwright spec (`e2e/tests/api/reload.spec.ts`): the e2e script restarts the Postgres container mid-suite (`docker compose -p prof-test restart postgres`); a later lexicon change still propagates within the window.
- [ ] p99 during a rebuild within budget on the small load script from T-014; numbers in the PR.

## Plan

## Follow-ups
