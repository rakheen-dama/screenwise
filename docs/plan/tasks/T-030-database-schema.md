---
id: T-030
title: "Schema hardening: constraints, partition maintenance, audit immutability, retention"
phase: 1
status: in_progress
owner: agent
model: opus
depends_on: [T-015]
human_gate: false
design_refs: [docs/design/10-data-model.md, docs/design/13-privacy-security.md, docs/standards/security.md]
---

## Goal

The skeleton schema (T-011) has the tables. Make them safe to run for a year.

## Scope

**Delivered by the skeleton (T-011):** every Phase 1 and 2 table with `client_id` on tenant tables; `decision` partitioned by month with `ensure_decision_partitions(date)` called at start-up; the `lexicon_version` NOTIFY trigger; `MigrationNamingTest`; the retention decision for `normalised_text` (owner, inbox 2026-09-25, option C: keep it; hash `original_text` only).

**Remaining:**

- Constraints: check constraints for enum-like columns, a primary key on `decision_signal`, and a foreign key from `decision_signal` to `decision` (which needs `created_at` on the child, as the T-011 migration notes; decide whether the key is worth the column).
- A unique index on `deep_review (client_id, decision_id)`, with `JdbcDeepReviewRepository.record` handling the conflict by returning the stored row, so two concurrent deep-review calls cannot queue twice (from T-012 follow-up 2).
- An index on `review_queue_item (status, created_at)` (from T-013 follow-up 9).
- `audit_log` append-only, enforced in the database by a trigger that rejects UPDATE and DELETE (from T-013 follow-up 9).
- Partition maintenance: a scheduled job creates next month's partition; a documented procedure for detaching old ones; decide on a DEFAULT partition as a safety net, detached before a month is attached (from T-011 follow-up).
- Retention job: after the configured period, replace `decision.original_text` with a salted hash (section 14); period and schedule configurable; off by default until the information officer confirms the period (open inbox item).
- `exemplar.normalised_text` fills from Phase 1 for every reviewed item, ALLOW verdicts included, and the owner's retention answer covered `decision` only (from T-013 follow-up 7). Raise an inbox question before touching it; implement the rule the answer gives, or ship the job with exemplars excluded and say so.
- Merged migrations are never edited (hard rule): a unit test compares each migration file under `db/migration` with a committed checksum list, so an edit to a merged migration fails `verify` and a new migration adds its own line. Flyway's own validation only sees drift against a database.
- Migrations forward-only, one concern each, named by the rule in `coding-standards.md`.

## Out of scope

- `decision.client_ref` and the idempotency index (T-034 adds its own migration), `model_version` (Phase 3).

## Acceptance criteria

- [ ] Unit tests cover the retention and partition services with the database behind an interface, and the deep-review conflict handling.
- [ ] `e2e/tests/api/schema.spec.ts`: an UPDATE and a DELETE on an `audit_log` row through psql are rejected. `fixtures.ts` gains a write-capable helper (`sqlWrite`, separate from the read-only `sql()`), used by specs only to set up state, skipped outside prof-test like `sql()`.
- [ ] Same spec: the `e2e` profile sets a short retention period and a frequent schedule; the spec inserts a decision dated before the period through `sqlWrite` and polls until `original_text` is a hash while `normalised_text` is unchanged.
- [ ] The migration checksum test fails when a listed migration's content changes (shown in the PR with a scratch edit, then reverted).
- [ ] `prof-test` starts from empty with all migrations applied (the smoke spec).
- [ ] `./scripts/verify.sh` and `./scripts/e2e.sh` pass.

## Plan

## Follow-ups
