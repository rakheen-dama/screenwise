---
id: T-045
title: "Starter data: LLM-drafted lexicon, restricted names, vocabulary and golden set for the owner to edit"
phase: 1
status: done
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
- `docker-compose.data.yml`: a prof-test overlay that seeds the real `lexicon/`, `restricted-names/` and `benign-vocab/` folders instead of `data/examples`, for a local demo with real content.
- ADR 0006 amended; `data/CLAUDE.md`, `docs/standards/sensitive-content.md` and `docs/guides/human-data-tasks-examples.md` say what drafting is allowed.

## Out of scope

- Languages beyond the four launch languages (each is one more file; the candidates folder already holds ProfanityBench rows for the rest).
- Any claim of completeness or legal correctness: H-002, H-003 and H-005 remain the human tasks that finish this.

## Acceptance criteria

- [x] `./scripts/verify.sh` validates every new file (`DataDirectoryValidationTest`), and the golden-set files load through the harness. (verify green: 7,339 core and 270 app tests)
- [x] Every drafted row carries the LLM-draft provenance; every SEVERE row's note says it needs two-person confirmation. (the exact string `LLM draft (Claude), 2026-09-26, unreviewed` in 105 lexicon provenances, 20 restricted legal-basis fields, 3 vocabulary headers and 96 golden-set notes; the 7 SEVERE rows name two-person confirmation)
- [x] `docker compose -f docker-compose.test.yml -f docker-compose.data.yml up --build --wait` seeds the real data and `/v1/screen` answers from it. (seed: 105 lexicon entries, 18 ACTIVE restricted names, 388 vocabulary tokens; probes in `PROGRESS.md`)
- [ ] The owner has reviewed the PR (human gate); merging is the approval.

## Plan

Author per file, validate, seed on prof-test, screen a handful of items by hand, open the PR for the owner.

## Follow-ups

- **H-002:** the consultants' job is now review, not authoring: every row in `data/lexicon/*.csv` says `LLM draft (Claude), 2026-09-26, unreviewed`. Confidence by language: high for English and Afrikaans, medium for the shared Nguni rows in `zu.csv`, low for the rows whose notes say so and for `xh.csv` as a whole. The ProfanityBench candidates remain the checklist for the other nine languages.
- **H-003:** every legal basis in `restricted-names.csv` asks for a second human (`legal to confirm` the basis or the section, or `legal to decide` on the two DRAFT examples); two PROTECTED_MARK rows are DRAFT examples for legal to decide. The `support` qualifier on RN-0101 blocks a genuine beneficiaries' support group (GS-RN-0003); legal should narrow it or accept the false positive.
- **H-004 / T-044:** `names-za.txt` and `places-za.txt` are hand-written stand-ins for the Wikidata and GeoNames imports; `staples-groups.txt` is the file the sources list leaves to humans and should keep growing.
- **H-005:** 96 items across nine themed files. Several items are labelled with the human truth rather than what the current thresholds give (GS-EN-0014, GS-EN-0015, GS-AF-0011, GS-ZU-0011, GS-ZU-0013, GS-ZU-0014, GS-EV-0006): they are the tuning questions, and each note says so. `baseline.json` still has no limits; T-026 sets them.
- **T-021 / T-022:** the traps in `traps.jsonl` and `af-core.jsonl` depend on allow-phrases, STEM and ANYWHERE matching, and on fuzzy matching being guarded by the benign vocabulary (LEX-en-0022 keeps tolerance 0 until then; LEX-en-0024 keeps tolerance 1 and the koffer trap shows the cost).
- **T-024:** the tokeniser decides what stop words such as `and`, `the`, `van`, `se` do to coverage; today they count as unknown, which is why the ALLOW items here stay at four words or fewer with at most one unknown.
