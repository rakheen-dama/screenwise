---
id: T-021
title: Repositories, data importer and snapshot loader
phase: 1
status: todo
owner: agent
model: opus
depends_on: [T-016, T-020]
human_gate: false
design_refs: [docs/design/10-data-model.md, docs/design/04-tier1-pipeline.md]
---

## Goal

Get curated data from `data/` into Postgres, and from Postgres into an `EngineSnapshot` at start-up.

## Scope

- Repositories with explicit SQL for lexicon, exceptions, restricted names, vocabulary, policy profiles, versions.
- Importer (command-line runner or admin-only endpoint, off by default): validates with the T-004 loaders, upserts, bumps `lexicon_version`, writes `audit_log`. Idempotent.
- Snapshot loader: builds the snapshot at start-up; start-up fails fast and clearly if data is invalid; readiness probe reflects snapshot state.

## Acceptance criteria

- [ ] Importing the example data twice yields one version bump and no duplicates.
- [ ] Application starts, builds a snapshot from the database, and reports versions on an actuator info contributor.
- [ ] Invalid data in the database prevents readiness and logs entry ids, not text.

## Plan

## Follow-ups
