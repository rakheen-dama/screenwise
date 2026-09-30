---
id: T-044
title: "Benign vocabulary importers for the approved sources"
phase: 1
status: in_progress
owner: agent
model: opus
depends_on: [T-024, H-004]
human_gate: false
design_refs: [docs/design/04-tier1-pipeline.md, data/benign-vocab/SOURCES.md, data/benign-vocab/README.md]
---

## Goal

Turn the sources the owner approved in `data/benign-vocab/SOURCES.md` into benign-vocabulary files under `data/benign-vocab/`. Coverage is "likely the single biggest lever on the 90% target" (design 5.4), and no other task produces the vocabulary itself. Found in the T-015 ordering review.

## Scope

- One repeatable import script per approved source, under `scripts/vocab/`. Each script downloads the pinned file, derives tokens, and writes `data/benign-vocab/<kind>-<source>.txt` with the header `README.md` requires (source, licence with link, kind, languages).
- Sources, in order of value:
  1. place names: GeoNames ZA, the OpenStreetMap South Africa extract, and Stats SA census place names (acknowledged, never exported);
  2. first names and surnames from Wikidata (CC0), filtered to names used in South Africa;
  3. per-language common words derived from the SADiLaR NCHLT corpora and the Leipzig downloadable corpora (frequency-ranked, with a cut-off documented per language);
  4. the Afrikaans Hunspell list and the other South African Hunspell dictionaries, where their licence files allow.
- Rows marked Excluded in `SOURCES.md` are never used, and no source outside the table is scraped (sensitive-content standard).
- Record the exact file version, download URL and date for each source, so a rerun is reproducible.
- Tokens are lower-cased with `Locale.ROOT` and deduplicated. Tokens that are also lexicon terms are reported by the T-024 cross-dataset rule and left out.
- Report coverage before and after on the synthetic golden set, and on H-005's golden set once it exists.

**Owner's lists (2026-09-30, PR #66).** `data/benign-vocab/` already holds `places-za-cities`, `places-za-curated`, `places-za-nature`, `names-first-za`, `names-surnames-za`, `words-af-hunspell`, `words-staples-groups-2`, `words-traps` and `words-en-profanitybench`, built by the owner's own generator (kept outside the repo because it holds lexicon spellings). An importer for a source those files already cover either reproduces the file from its pinned input or replaces it, and the PR says which. Sources approved in H-004 (inbox, 2026-09-30).

## Out of scope

- Group-name staples such as stokvel and burial society: the owner or consultants write those (`data/CLAUDE.md`).
- Loading and matching: T-024 (the index) and T-031 (the importer into the database).

## Acceptance criteria

- [ ] Every generated file validates in `./scripts/verify.sh` (`DataDirectoryValidationTest`) and names its source and licence in its header.
- [ ] Each script is rerunnable and produces byte-identical output from the same pinned input (a test over a small checked-in sample).
- [ ] A unit test shows a lexicon-term collision is reported by entry id and left out, never printed.
- [ ] Coverage on the golden set is reported in the PR, before and after.
- [ ] `./scripts/verify.sh` passes.

## Plan

(The implementing agent writes this before coding.)

## Follow-ups

(Proposed new tasks discovered while working.)
