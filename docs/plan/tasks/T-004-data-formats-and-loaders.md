---
id: T-004
title: Data file formats, loaders, validation and synthetic fixtures
phase: 0
status: in_progress
owner: agent
model: opus
depends_on: [T-003]
human_gate: true
design_refs: [docs/design/04-tier1-pipeline.md, docs/design/08-restricted-names.md, docs/standards/sensitive-content.md, data/README.md]
---

## Goal

Humans need a stable, documented format to start filling in lexicon, restricted names and benign vocabulary. The engine needs loaders that reject bad data loudly.

## How to run

Run this task in an interactive session, not the headless loop: it edits files under `data/`, which needs a human's approval at the prompt.

## Scope

- Confirm or refine the draft formats in `data/*/README.md` and `data/examples/`. Any change to the draft needs human approval in the PR (that is why this task is `human_gate: true`).
- Core loaders that read from a `Reader`: `LexiconEntry`, `LexiconException` (allow-phrase), `RestrictedName`, `BenignVocabulary`. Line-numbered, entry-id-based error messages that never echo term text.
- A validation entry point runnable from Maven (test or exec) that checks every file under `data/` and fails on: duplicate ids, unknown enum values, fuzzy tolerance on short terms, allow-phrase that does not contain its term, missing legal basis.
- Validation covers `data/candidates/**` for format only (DRAFT rows may have empty target groups); the engine loaders and the importer in T-031 must refuse any row whose status is not ACTIVE.
- Shared synthetic fixtures for tests (`zzbadword`, `zzslur`, `zzmild`, `zzbrand` and obfuscations) in a reusable test-support location.

## Acceptance criteria

- [ ] Example files load; each validation rule has a failing-case test.
- [ ] Error messages identify file, line and entry id, and contain no term text (tested).
- [ ] `data/*/README.md` documents every field with an example and states which fields humans must fill.
- [ ] CI runs data validation as part of `verify`.

## Plan

## Follow-ups
