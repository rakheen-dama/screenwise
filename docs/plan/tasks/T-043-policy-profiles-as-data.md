---
id: T-043
title: "Policy profiles as data: table rows, JSON form, snapshot loading and reload on activation"
phase: 1
status: in_progress
owner: agent
model: opus
depends_on: [T-025]
human_gate: false
design_refs: [docs/design/09-policy-profiles.md, docs/design/10-data-model.md, docs/adr/0003-in-process-first-call.md]
---

## Goal

The engine's policy profiles (T-025, core) come from the `policy_profile` table, are versioned per decision, and a newly activated profile version is live without a restart, the same way a lexicon change is.

## Scope

**Delivered by the skeleton (T-011, T-010):** the `policy_profile` table (`name`, `version`, `rules` JSONB, `status`), empty; `SnapshotBuilder.profiles(...)`; the snapshot serving the built-in `default` profile (the marker on `SnapshotReloader.build`); `Versions.policy` stored with every decision; a request naming an unknown profile is 400 (T-012); `/actuator/info` lists each profile's version.

**Remaining, in the app's `policy` feature package:**

- The JSON form of a profile, parsed with Jackson into T-025's core model (core may take libraries since 2026-09-26, so the parser can live in core or the app; decide when the task starts); parse failures raise `SnapshotLoadException` naming row and field, never a value.
- A migration inserting `default`, `strict` and `lenient` at version 1, ACTIVE, whose JSON equals T-025's core constants (a unit test asserts equality).
- `SnapshotSource.load()` reads ACTIVE profiles in the same repeatable-read transaction as the lexicon; `SnapshotReloader.build` passes them to the builder; the built-in fallback goes.
- Change detection: a new ACTIVE profile version notifies (`NOTIFY screenwise_versions` from a trigger on `policy_profile`), and the reloader's version check covers policy versions as well as the lexicon version (extend T-032's check if it landed first, or leave the note for T-032).
- Activation stays a database operation in Phase 1 (an operator inserts the row; documented in `docs/runbook/operations.md` or the import runbook); console editing of profiles is Phase 2.

## Out of scope

- The profile model and rules (T-025), threshold tuning (Phase 3), a console page for profiles (Phase 2).

Note: `sqlWrite` (a write-capable `e2e/tests/fixtures.ts` helper) is created by T-030. If T-030 has not merged yet, add it here in the same form and let T-030 reuse it.

## Acceptance criteria

- [ ] Unit tests: JSON to core model for every field; the three seeded profiles equal the core constants; invalid JSON fails naming row and field only; the reloader detects a policy version change.
- [ ] `e2e/tests/api/smoke.spec.ts`: `/actuator/info` lists `default`, `strict` and `lenient` with their versions.
- [ ] `e2e/tests/api/screen.spec.ts`: the seeded LOW term (`LEX-zz-0003`) is not BLOCK under `default` and is BLOCK under `strict`; the seeded HIGH term is BLOCK under `default` and REVIEW under `lenient`, each carrying `versions.policy` of the profile used.
- [ ] `e2e/tests/api/reload.spec.ts` (or a new `policy.spec.ts`): activating `default` version 2 through `sqlWrite` changes `versions.policy` in `/v1/screen` responses within seconds, without a restart.
- [ ] The `SKELETON` marker on `SnapshotReloader` is removed; `./scripts/verify.sh` and `./scripts/e2e.sh` pass.

## Plan

## Follow-ups
