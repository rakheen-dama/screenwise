---
id: T-020
title: Database schema v1 with Flyway and Testcontainers
phase: 1
status: todo
owner: agent
model: opus
depends_on: [T-002]
human_gate: false
design_refs: [docs/design/10-data-model.md]
---

## Goal

The Phase 1 tables, created by migrations and proven against real Postgres.

## Scope

- Flyway, JDBC and Postgres driver dependencies; datasource configuration from environment.
- Migrations: extensions (`pg_trgm`, `vector`), `lexicon_entry`, `lexicon_exception`, `restricted_name`, `benign_vocab`, `lexicon_version`, `policy_profile`, `decision` (monthly partitions plus a partition-maintenance approach), `decision_signal`, `audit_log` (append-only, enforced by trigger or privileges).
- Testcontainers base class using the image from `docker-compose.yml`.
- Phase 2 and 3 tables (`deep_review`, `human_review`, `exemplar`, `review_queue_item`, `model_version`) are out of scope.

## Acceptance criteria

- [ ] `*IT` tests migrate an empty database and verify constraints: enum-like checks, foreign keys, `client_id` not null on tenant tables, audit log rejects update and delete.
- [ ] Partition creation for the current and next month is automated and tested.
- [ ] Application context starts against the Compose database.

## Plan

## Follow-ups
