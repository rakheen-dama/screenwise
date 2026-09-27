---
id: T-024
title: Tokeniser and benign-vocabulary coverage
phase: 1
status: in_progress
owner: agent
model: opus
depends_on: [T-020]
human_gate: false
design_refs: [docs/design/04-tier1-pipeline.md]
---

## Goal

Measure how much of the input the system recognises as benign, so the policy layer can tell "clean" from "unknown".

## Scope

**Delivered by the skeleton (T-010):** `Words` (a word is a maximal run of letters, digits and marks; `forEach`, `isWholeWord`, `noWordsOutside`), `VocabularyIndex` as a hash set of tokens indexed through the primary candidate, and `Coverage(words, known)` whose `ratio()` is 0 for text with no words, so empty or symbol-only input is uncertain. Keep that rule.

**Remaining:**

- Tokeniser rules for short names: apostrophes and hyphens inside words, digits, emoji tokens (T-020 reduces an emoji sequence to its base code points; making each one a token is this task's). `Words` is shared with both matchers' whole-word test, so a change here changes lexicon boundaries: run the matcher tests, and own `Words` (T-021 and T-023 do not edit it).
- Compact in-memory structure with per-token kinds (name, place, word from `BenignVocabulary.kind`). Measure before choosing (hash set of strings, sorted hashes, minimal perfect hash) for 2 million tokens.
- `Coverage` gains the unknown-token count and the length of the longest unknown token (its length, never its text: it is screened content).
- Lookup without allocation per token (today a `substring` per word).
- Cross-dataset check (from T-004 follow-up 1): tokens that are also lexicon terms are reported at build time by token line and entry id only, as a `DataSetValidator` rule so the importer's dry run (T-031) shows it too.

## Out of scope

- Weighting by token kind or language (Phase 3), the locale hint (T-026).

## Acceptance criteria

- [ ] Coverage is 1.0 for an all-known input, 0.0 for all-unknown and for no words, and correct for mixes; apostrophe, hyphen, digit and emoji tokens are tested; unknown count and longest-unknown length are tested.
- [ ] Matcher tests (T-010, T-021, T-023 where merged) still pass with the new boundaries.
- [ ] Memory for 2 million synthetic tokens is measured and reported in the PR.
- [ ] Lookup does not allocate per token on the hot path, shown by an allocation-counting test or profiling output in the PR.
- [ ] The cross-dataset rule reports a synthetic token that is also a lexicon term, naming line and entry id only.
- [ ] Every `SKELETON` marker naming T-024 is removed; `./scripts/verify.sh` and `./scripts/e2e.sh` pass (coverage changes can move existing e2e cases between ALLOW and REVIEW).

## Plan

## Follow-ups
