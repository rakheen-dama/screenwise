---
id: T-031
title: "Data importer: command line and admin import with validation, versioning and audit"
phase: 1
status: todo
owner: agent
model: opus
depends_on: [T-011, T-004, T-015]
human_gate: false
design_refs: [docs/design/10-data-model.md, docs/design/04-tier1-pipeline.md, docs/standards/sensitive-content.md]
---

## Goal

Get curated data from `data/` into Postgres safely and repeatably. The skeleton's start-up seed (T-011) becomes a proper importer.

## Scope

- Importer as a Spring Boot command-line runner (`--import=<path>`) and as an admin-only console action for `lexicon_editor` and `legal_editor`.
- Validates with the T-004 loaders; refuses any row that is not ACTIVE; upserts by id; bumps `lexicon_version` once per import; writes `audit_log`; idempotent.
- Dry-run mode printing counts by category and language, never terms.
- Empty-lexicon readiness (owner, inbox 2026-09-25, option B): the `snapshot` readiness indicator reports DOWN while the served snapshot has no ACTIVE lexicon entries, unless `screenwise.snapshot.allow-empty-lexicon` is true (default false; the dev and `e2e` profiles may set it). Version 1, the empty data set from the first migration, therefore never takes traffic in production.

## Acceptance criteria

- [ ] Unit tests: idempotence, refusal of DRAFT rows, one version bump per import, dry-run output contains no term text.
- [ ] Unit tests: readiness DOWN on an empty lexicon by default, UP when the property allows it, UP once entries are loaded.
- [ ] Playwright spec: import through the console, see the version change in `/actuator/info` and a new block on the API.

## Plan

## Follow-ups
