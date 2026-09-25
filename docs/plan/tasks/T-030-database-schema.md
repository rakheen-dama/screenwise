---
id: T-030
title: "Schema hardening: constraints, partition maintenance, audit immutability, retention"
phase: 1
status: todo
owner: agent
model: opus
depends_on: [T-011, T-015]
human_gate: false
design_refs: [docs/design/10-data-model.md, docs/design/13-privacy-security.md]
---

## Goal

The skeleton schema (T-011) has the tables. Make them safe to run for a year.

## Scope

- Constraints: check constraints for enum-like columns, foreign keys, `client_id NOT NULL` on tenant tables, unique keys for idempotency.
- `audit_log` append-only, enforced in the database (rule or trigger rejecting UPDATE and DELETE).
- Partition maintenance: scheduled creation of next month's `decision` partition; a documented procedure for detaching old ones.
- Retention job: after the configured period, replace `decision.original_text` with a salted hash (design section 14); off by default until the information officer confirms the period (inbox item). Only `original_text` is hashed: `normalised_text` is kept as is (owner, inbox 2026-09-25, option C).
- Migrations are forward-only, one concern each, named by the rule in `coding-standards.md`.

## Acceptance criteria

- [ ] Unit tests cover the retention and partition services with the database behind an interface.
- [ ] Playwright API specs prove: an update to an audit row through any path is impossible (verified via an admin-only diagnostic endpoint in the `e2e` profile, or a psql step in the e2e script), and a decision older than the retention period comes back hashed after the job runs.
- [ ] `prof-test` starts from empty with all migrations applied (the e2e smoke test).

## Plan

## Follow-ups
