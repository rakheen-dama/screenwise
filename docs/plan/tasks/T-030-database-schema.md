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

Decisions (recorded in `docs/design/10-data-model.md` and the runbook):

- **Foreign key from `decision_signal`: yes.** Add `decision_created_at` (backfilled from `decision`) and a composite key to `decision (id, created_at)`. It costs one timestamp per signal; it makes the relation explicit, stops a partition being detached while its signals remain, and is the column a later partitioning of `decision_signal` needs. Surrogate `id` identity as the primary key (signals have no natural key).
- **No DEFAULT partition.** Rows in a default partition block creating the month they belong to until someone moves them by hand; a missing partition instead fails the batch loudly (`screenwise.decisions.dropped{reason=write_failed}`). The partition job runs daily and at start-up, and always creates next month, so it has to fail for about a month before a write fails; its failures are counted (`screenwise.partitions.failures`).
- **Retention hashes in Java with HMAC-SHA256** keyed by `screenwise.retention.salt` (from the environment, at least 32 characters), stored as `hmac-sha256:<hex>`, and marks the row with `original_text_hashed_at`, so the job never re-hashes and a text that looks like a hash is still hashed. Batches use `for update skip locked`, so instances share the work. Off by default; `period` has no default (the information officer sets it); `enabled` without `period` or `salt` stops start-up.
- **Exemplars excluded** from retention: inbox question raised; the job touches `decision.original_text` only.
- **Check constraints mirror the enums**; a unit test compares each `CHECK (<col> IN (...))` with its Java enum so a new constant without a migration fails `verify` instead of dropping decisions at run time. `policy_profile.status` is left to T-043, `provenance` is free text.

Migrations (one concern each):

1. `enum_checks`: check constraints on lexicon, restricted-name, vocabulary, decision, signal and review columns (and range checks on confidence, score, latency, fuzzy tolerance).
2. `decision_signal_keys`: `id` primary key, `decision_created_at`, foreign key.
3. `deep_review_unique`: remove duplicates (keep the first, as `find` returns), unique index on `(client_id, decision_id)`.
4. `review_queue_status_index`: index on `review_queue_item (status, created_at)`.
5. `audit_log_append_only`: statement trigger rejecting UPDATE, DELETE and TRUNCATE.
6. `decision_retention`: `original_text_hashed_at` and a partial index on `created_at` where it is null.

Code:

- `deepreview`: `DeepReviewRepository.record` returns the stored outcome; insert with `on conflict do nothing`; on conflict nothing is queued and the stored row is returned; `DeepReviewService` answers with it.
- `decision`: `DecisionRows.signals` carries `decisionCreatedAt`; `PartitionMaintenance` (scheduled, daily); `RetentionProperties`, `RetentionStore` + `JdbcRetentionStore`, `TextHasher`, `RetentionJob` (scheduled).
- `platform`: `@EnableScheduling`.
- Tests: `MigrationChecksumTest` with `src/test/resources/db/migration.sha256`; `EnumCheckConstraintTest`; unit tests for the jobs, hasher, properties and the deep-review conflict.
- e2e: `e2e/tests/api/schema.spec.ts` (audit log rejects UPDATE/DELETE/TRUNCATE; retention hashes an old decision and leaves `normalised_text`); `application-e2e.yml` sets retention on with period 1 day and a 2-second schedule (only decisions inserted two days back are old enough, so other specs are unaffected).

Risks: a check constraint that misses a value written today (the enum test covers it); the unique index on a prof-dev database with duplicates (the migration removes them); cron zone (jobs use UTC).

## Follow-ups
