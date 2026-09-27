---
id: H-002
title: Seed lexicon for English, Afrikaans, isiZulu and isiXhosa
phase: 0
status: todo
owner: human
depends_on: []
---

## Goal

A first real lexicon, built and validated by native speakers, in the format from T-004 (`data/lexicon/README.md`).

## Starting material

`data/candidates/profanitybench/` holds about 1,300 DRAFT rows for 13 SA languages and varieties, converted from the ProfanityBench dataset (MIT licence) by `scripts/import_profanitybench.py`. Treat them as a checklist to confirm, correct or reject, not as truth: severities and categories are unverified, the upstream data appears LLM-assisted, and the most important apartheid-era racial slurs are absent and must be added by the consultants. `REPORT.md` in that folder has counts per language.

On 2026-09-27, at the owner's request, 1,130 of those candidates were promoted unreviewed into `data/lexicon/` (1,035 `ACTIVE` rows, provenance marked `unreviewed`; see the promotion section of `REPORT.md`). The review below now happens on those lexicon rows: confirm each one and rewrite its provenance, correct it, or set it `RETIRED`. The 186 rows still in `data/candidates/profanitybench/` are the ones held back (a duplicate of an existing term, 3 characters or fewer, or a source category that mentions affectionate teasing). Ordinary words the source tagged as insults were promoted too (LEX-af-0030 is one), so the review matters before any production import.

## Checklist

- [ ] Engage a paid linguistic consultant per language group.
- [ ] Review the ProfanityBench candidates per language: accept (set ACTIVE, fix fields), correct, or delete the row.
- [ ] For each term: variants, language, category, target group, severity, match mode, fuzzy tolerance, allow-phrases, provenance.
- [ ] Collect innocent-word traps per language (words that contain or resemble offensive terms) for the golden set.
- [ ] Two-person review of every SEVERE entry.
- [ ] Deliver by PR into `data/lexicon/`. Engine work does not wait for this; the Phase 1 gate does.
