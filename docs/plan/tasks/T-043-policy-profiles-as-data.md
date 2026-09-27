---
id: T-043
title: "Policy profiles as data: table rows, JSON form, snapshot loading and reload on activation"
phase: 1
status: done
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

- [x] Unit tests: JSON to core model for every field; the three seeded profiles equal the core constants; invalid JSON fails naming row and field only; the reloader detects a policy version change.
- [x] `e2e/tests/api/smoke.spec.ts`: `/actuator/info` lists `default`, `strict` and `lenient` with their versions.
- [x] `e2e/tests/api/screen.spec.ts`: the seeded LOW term (`LEX-zz-0003`) is not BLOCK under `default` and is BLOCK under `strict`; the seeded HIGH term is BLOCK under `default` and REVIEW under `lenient`, each carrying `versions.policy` of the profile used.
- [x] `e2e/tests/api/reload.spec.ts` (or a new `policy.spec.ts`): activating `default` version 2 through `sqlWrite` changes `versions.policy` in `/v1/screen` responses within seconds, without a restart.
- [x] The `SKELETON` marker on `SnapshotReloader` is removed; `./scripts/verify.sh` and `./scripts/e2e.sh` pass.

## Plan

Parser lives in the app: Jackson is test-scope in core, and the app already has Jackson 3, so no new core dependency or ADR.

- **JSON form** (`rules` column; name and version stay columns): `{"thresholds": {CATEGORY: {SEVERITY: {"review": r, "block": b}}}, "uncertainty": {"minimumCoverage": c, "modelConfidence": m}, "verifiedOwners": [ids]}`. Every field is required, unknown fields are rejected, numbers must be JSON numbers.
- **`app.policy.PolicyProfileJson`** (new feature package): `parse(name, version, json)` walks the Jackson tree by hand, so every failure names the field path (`thresholds.PROFANITY.LOW.review`) and never a value; the core constructors' own checks (ordering, completeness, ranges) are wrapped with the path. It throws `IllegalArgumentException` whose message starts `policy_profile <name> version <n>:`, and `SnapshotRows.policyProfile` turns that into `SnapshotLoadException`.
- **Migration** `V202609271100__policy_profiles_as_data.sql`:
  - a CHECK constraint on `status` (mirrors `EntryStatus`, added to `EnumCheckConstraintTest`) and on `version >= 1`
  - a partial unique index so a name has at most one ACTIVE version
  - triggers that reject UPDATE of `name`, `version` or `rules`, DELETE of anything but a DRAFT, and TRUNCATE, so a version always means one set of rules (only `status` changes); added after the security review
  - an audit trigger writing `audit_log` for every insert, status change and delete, and a CHECK on names; added after the security review
  - a statement-level `NOTIFY screenwise_versions` on insert, update and delete
  - seeds `default`, `strict` and `lenient` at version 1, ACTIVE
- **Snapshot source**:
  - `SnapshotData` gains `profiles`.
  - New `SnapshotVersion(lexicon, policies by name)`: `SnapshotSource.currentVersion()` returns it, and `SnapshotData.version()` derives it.
  - `load()` reads ACTIVE profiles inside the same repeatable-read transaction.
- **Reloader**:
  - `Status` holds a `SnapshotVersion` and keeps `lexiconVersion()` as a derived accessor; any difference, lexicon or policy, triggers a rebuild.
  - `build` passes `data.profiles()` and refuses a data set without `default` (the profile a request gets when it names none), so a bad activation degrades instead of breaking default requests.
  - The SKELETON marker goes.
- **Unit tests**:
  - `PolicyProfileJsonTest`: every field; path-only messages for syntax, missing, unknown, wrong type, out-of-range and misordered values.
  - `PolicyProfileSeedTest`: the migration's JSON rows equal `PolicyProfile.builtIn()`.
  - `SnapshotReloaderTest`: a policy version change reloads; a missing `default` degrades.
  - `JdbcSnapshotSource` wraps parse failures.
- **e2e**:
  - smoke: `/actuator/info` lists the three profiles.
  - screen: LOW and HIGH terms under default, strict and lenient.
  - new `policy.spec.ts`: activates `default` v2 (same rules) through `sqlWrite` and polls `versions.policy`; it also checks the rules-immutability trigger.
- **Docs**:
  - design 09 and 10 (JSON form, status constraint, one ACTIVE per name)
  - runbook: how to activate a profile version
  - screenwise-app `CLAUDE.md` `policy` package line
- **Risks**:
  - The e2e specs share one stack: `policy.spec` changes `default`'s version, so the other specs assert `versions.policy` exactly only for strict and lenient.
  - A parse failure on start-up stops the instance, which is the same as a bad lexicon row today.

## Follow-ups

- **Phase 2 profile editor:** a stored version's rules are immutable at every status, DRAFT included, and a version never returns to DRAFT. The console editor must either create a new DRAFT version per edit or relax the trigger for DRAFT rows through a new migration and an ADR.
- **T-033 (scope note added here):** if the verified-owner claim field is added, bind a claim to the calling client. A profile's `verifiedOwners` is data that any request can select by name.
- **Operator roles:** production needs per-operator database roles with INSERT on `policy_profile` and `audit_log`, so the audit actor means something. Fold this into T-039 (deployment) when its runbook is written.
