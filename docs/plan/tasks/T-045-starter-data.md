---
id: T-045
title: "Starter data: LLM-drafted lexicon, restricted names, vocabulary and golden set for the owner to edit"
phase: 1
status: in_progress
owner: agent
model: fable
depends_on: []
human_gate: true
design_refs: [ docs/adr/0006-human-owned-sensitive-data.md, docs/standards/sensitive-content.md, data/README.md]
---

## Goal

Give the human data tasks a starting point instead of a blank page, under the supervised-drafting rule the owner set on 2026-09-26 (ADR 0006, amended): an agent drafts real content into the real files, every row says it is an unreviewed LLM draft, and the owner's PR review is the human approval. The mechanics (formats, validators, seed import, loaders) are exercised with real rows for the first time, and adding a language is one more file.

## Scope

- `data/lexicon/en.csv`, `af.csv`, `zu.csv`, `xh.csv`: a starter lexicon per launch language, with provenance `LLM draft (Claude), 2026-09-26, unreviewed` and a confidence note on every row the model is unsure of. Rows are ACTIVE so the demo works; the owner strikes or edits in review.
- `data/restricted-names/restricted-names.csv`: impersonation targets (public institutions and banks) with qualifiers, and the legal basis marked for legal to confirm.
- `data/benign-vocab/`: hand-curated files the sources list leaves to humans: group-name staples, common first names and surnames, place names. Importers for external sources stay T-044.
- `data/golden-set/`: one file per theme with real-language items built on the drafted rows; `baseline.json` stays without limits until T-026 runs the set.
- `docker-compose.data.yml`: a prof-test overlay that seeds `data/` instead of `data/examples`, for a local demo with real content.
- ADR 0006 amended; `data/CLAUDE.md`, `docs/standards/sensitive-content.md` and `docs/guides/human-data-tasks-examples.md` say what drafting is allowed.

## Out of scope

- Languages beyond the four launch languages (each is one more file; the candidates folder already holds ProfanityBench rows for the rest).
- Any claim of completeness or legal correctness: H-002, H-003 and H-005 remain the human tasks that finish this.

## Acceptance criteria

- [ ] `./scripts/verify.sh` validates every new file (`DataDirectoryValidationTest`), and the golden-set files load through the harness.
- [ ] Every drafted row carries the LLM-draft provenance; every SEVERE row's note says it needs two-person confirmation.
- [ ] `docker compose -f docker-compose.test.yml -f docker-compose.data.yml up --build --wait` seeds the real data and `/v1/screen` answers from it.
- [ ] The owner has reviewed the PR (human gate); merging is the approval.

## Plan

Author per file, validate, seed on prof-test, screen a handful of items by hand, open the PR for the owner.

## Follow-ups
