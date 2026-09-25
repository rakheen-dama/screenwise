---
id: T-020
title: Normalisation pipeline with multiple candidates
phase: 1
status: in_progress
owner: agent
model: fable
depends_on: [T-015]
human_gate: false
design_refs: [docs/design/04-tier1-pipeline.md, docs/adr/0008-walking-skeleton-first.md]
---

## Goal

Turn raw input into a small, bounded set of normalised candidates that defeat common evasion, while keeping a map back to the original text.

## Scope

**Delivered by the skeleton (T-010):** the `Normaliser` interface (first candidate is primary), `NormalisedText` (code points plus a per-combining-sequence offset map to the original), `DefaultNormaliser` with NFKC, `Locale.ROOT` lower case and fixed digit folding (`0 3 4 5 7`, never `1`) emitted as a second candidate when it changes anything, and `Words` (word boundaries; T-024 owns it). Terms, names and vocabulary are indexed through the same normaliser's primary candidate (`SnapshotBuilder`); keep that contract, so the primary candidate stays the cache key (T-034) and the stored `normalised_text` (T-011).

**Remaining, from section 5.1:**

- Confusable folding. `screenwise-core/CLAUDE.md` expects ICU4J, but core has no runtime dependency today and any new one needs an ADR. Write the ADR (next free number, status proposed) weighing ICU4J (`SpoofChecker` skeletons, a large jar, start-up cost) against a JDK-only table covering the confusables that matter for short names (Cyrillic and Greek look-alikes, fullwidth forms already handled by NFKC). Name the trade-off; the human accepts.
- Zero-width and format character removal (`Cf`: zero-width space and joiner, bidi marks). The API rejects control characters but lets `Cf` through, so a zero-width character inside a term evades the skeleton matcher (from T-012 follow-up 8).
- Diacritic stripping as an extra candidate (Tshivenda, Sepedi and Afrikaans marks used or dropped inconsistently).
- Leetspeak and symbol substitution with ambiguous mappings producing several candidates (`1` is `i` or `l`; `@`, `$`, `|`), replacing the fixed folding.
- Number-only words: decide whether digit folding touches a word with no letters (today `2024` becomes a letter string; harmless under whole-word matching, wrong once modes widen). Recommend leaving all-digit words alone; record the rule in `04-tier1-pipeline.md` (from T-010 follow-up 4).
- Repeated-character collapse, separator removal as an extra candidate, emoji to token.
- Hard cap on candidates, set on `SnapshotBuilder` (default 16), with a deterministic priority order; the primary candidate is always first and never changes for a given input across versions of the same steps.
- Offset map exact for every step, including the ones that expand or contract text (T-010 risk note: NFKC was exact only per combining sequence).
- Steps composable, individually tested, allocation-conscious (no regex, no streams, no boxing inside per-character loops).

## Out of scope

- The tokeniser and `Words` (T-024), match modes (T-021), running the restricted-name matcher and coverage on every candidate (T-023, T-026).
- Changing the API's validation: `ScreeningService` keeps rejecting control characters; `Cf` characters are normalised away, not rejected.

## Acceptance criteria

- [ ] Table-driven tests for each step, with synthetic words carrying Tshivenda, Sepedi and Afrikaans diacritics, mixed scripts, emoji sequences, surrogate pairs, and a fixture term with a zero-width space and a zero-width joiner inside it (from T-012 follow-up 8).
- [ ] Properties over generated Unicode input, in plain JUnit: no exception, each candidate is idempotent under the pipeline, candidate count within the cap, offset map valid (in bounds, monotone, every output code point maps to an original span).
- [ ] Ambiguous leet (`1`) yields both readings; `zzb4dw0rd`, `z z b a d w o r d`, `zzbaaadword`, `zz-bad-word` and `zzbadword` with a zero-width space inside all produce a candidate equal to `zzbadword`; the primary candidate of `zzbadword` is unchanged.
- [ ] The number-only word rule is recorded in `docs/design/04-tier1-pipeline.md` and tested.
- [ ] An ADR is proposed for the confusable-folding dependency decision (ICU4J or JDK-only), and `screenwise-core/CLAUDE.md` says what was chosen.
- [ ] `e2e/tests/api/screen.spec.ts` gains a case: the obfuscated HIGH term with a zero-width space inside it is BLOCK through `/v1/screen` (the skeleton lets it through).
- [ ] A timing test shows 100 code points normalise in well under 1 ms after warm-up; numbers in the PR (the JMH benchmark is T-038's).
- [ ] Every `SKELETON` marker naming T-020 is removed; `./scripts/verify.sh` passes.

## Plan

## Follow-ups
