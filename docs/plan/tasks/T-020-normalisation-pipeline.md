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

**Shape.** `DefaultNormaliser` stays the only `Normaliser`; it orchestrates package-private step classes in `normalise`, each a static function over `NormalisedText` that returns the same instance when it changes nothing (so "changed" is an identity check and unchanged text allocates nothing). `Growable` becomes `TextBuilder`. A bounded `Candidates` accumulator keeps insertion order, rejects duplicate texts and stops at the cap.

**Primary candidate** (canonical, applied once, in this order):

1. `Presentation.strip`: on the raw code points, before NFKC so that a mark separated from its base by a removed character still composes. Removes `Cf` (zero-width space and joiner, bidi marks, soft hyphen, tags), variation selectors (`FE00–FE0F`, `E0100–E01EF`), emoji skin-tone modifiers (`1F3FB–1F3FF`) and the keycap enclosing mark `20E3`. This is also the "emoji to token" step: an emoji sequence reduces to its base code points, one token each for T-024.
2. `CaseFold`: NFKC and `Locale.ROOT` lower case per combining sequence (today's code, ASCII fast path kept), with `Confusables.fold` applied between NFKC and lower case so uppercase and lowercase look-alikes map separately (Cyrillic `Н`→`H`→`h`; Greek `ν`→`v` but `Ν`→`N`→`n`). A sequence in which a fold happened is NFKC'd again so a Latin base recomposes with a following mark (idempotence).
3. `Confusables`: a sorted JDK-only table, range-guarded so ASCII never looks it up: Cyrillic and Greek letters that are visually identical to Latin letters in upright type, plus `ı`, `ɡ`, `ȷ`. No multi-character skeleton rules (`rn`→`m`), which is the reason ICU's `SpoofChecker` is the wrong tool for text normalisation (ADR 0009, proposed).

**Extra candidates**, applied cumulatively to every candidate so far, in this order, until the cap: `Diacritics.strip` (NFD, drop `Mn`, NFC, per non-ASCII code point) → `Leet.readings` (table with up to two readings per code point: `0 1 3 4 5 7 8 @ $ ! | +`; `1` and `|` read as `i` then `l`; readings enumerated in binary order, first readings first; a word with no letter is left alone: the number-only rule) → `Separators.remove` (drop every code point that is not a letter, digit or mark) → `Repeats.collapse` (a run of three or more identical code points becomes one, so `zz` survives). Leet runs before separators so `z z b @ d` reaches `zzbad`; separators run before repeats so `b a a a d` reaches `bad`.

**Cap.** `DefaultNormaliser(int maxCandidates)`, default 16, `SnapshotBuilder.maxCandidates(int)`; the primary is always first and does not depend on the cap.

**Offsets.** Removal drops entries; expansion repeats the span; contraction (composition, repeat collapse) spans first start to last end. The property test checks bounds, monotone starts and ends, and that every output code point has a non-empty span.

**Tests.** One table-driven test class per step; `DefaultNormaliserTest` for composition, the acceptance strings, the cap and ordering; `NormalisationPropertiesTest` over a seeded generator (interesting pools plus random scalar values, lengths 0–100, ~3,000 inputs): no exception, candidate count ≤ cap, no duplicates, offsets valid, every candidate is its own primary (idempotence). Timing test publishes the average through JUnit's `TestReporter`. e2e: a new `screen.spec.ts` case for the HIGH term with a zero-width space, run with `./scripts/e2e.sh`.

**Docs.** ADR 0009 (JDK-only confusables, proposed), section 5.1 gains the step order, the number-only rule and the cap, `screenwise-core/CLAUDE.md` names the choice, `Normaliser` Javadoc states what the primary contains.

**Risks.** Separator removal joins every multi-word name into one candidate; whole-word matching still applies at its ends, but a term could appear across an original word boundary. Recorded as a follow-up for T-021/T-026 to weigh candidates by provenance. Confusable folding in the primary changes the cache key and stored text for mixed-script input only.

## Follow-ups
