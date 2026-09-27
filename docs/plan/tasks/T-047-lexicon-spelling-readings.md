---
id: T-047
title: "Lexicon spellings in their derived readings: marks and run-together multi-word terms"
phase: 1
status: in_progress
owner: agent
model: opus
depends_on: [T-021]
human_gate: false
design_refs: [docs/design/04-tier1-pipeline.md]
---

## Goal

A curated spelling should match the same word however the input writes the parts that normalisation treats as lossy. Today terms, variants and allow-phrases are indexed in their primary form only (`match.Patterns.of`), so there are two gaps:
- A spelling curated with a mark never matches the word typed without it. Input marks are stripped only in a derived candidate, and the pattern keeps its mark. This matters for Tshivenda, Sepedi and Afrikaans entries.
- A multi-word term never matches its words run together.

Raised by the T-021 code review. The first gap predates T-021 (T-010).

## Scope

- Index each term, variant and allow-phrase also in its diacritic-stripped reading, when that differs from the primary. Take the reading from the normaliser's own step. Do not copy the stripping rules into `match`.
- Index each multi-word term and variant also run together, as `Patterns.flat` already does for allow-phrases.
- A hit that needs an extra reading of the spelling counts as derived: it scores `LexiconMatcher.DERIVED_SCORE`, even in the primary candidate. Only an exact agreement between input and spelling scores 1.0. Occurrences still merge by original span, keeping the best score.
- Say in `04-tier1-pipeline.md` section 5.2 and `data/lexicon/README.md` how marks and spaces inside a curated spelling are matched.

## Out of scope

- Allow-phrases of three or more words joined in only some places. Their join patterns are unbounded; the gap is documented in 5.2.
- Fuzzy matching (T-022). Restricted names (T-023 decides how marks work there; restricted-name matching stays deterministic).

## Acceptance criteria

- [ ] A synthetic term with a mark (`zzrôot`) matches `zzroot` and `ZZRÔOT`. A mark-free term still matches marked input. Each case scores `DERIVED_SCORE` unless the input spells the word exactly as curated, which scores 1.0.
- [ ] A multi-word term (`zzbad word`) matches `zzbadword` as derived, in WHOLE_WORD and ANYWHERE modes. The spaced form still scores 1.0.
- [ ] An allow-phrase curated with a mark cancels its hit when the input omits the mark.
- [ ] One occurrence still gives one signal when several readings hit it.
- [ ] `LexiconMatcherTimingTest` (50,000 entries) stays within its bounds; build and match numbers in the PR.
- [ ] Design 5.2 and the lexicon README describe the rule; `./scripts/verify.sh` passes.

## Risks

- Stripping a mark can merge a term with an innocent word that the mark keeps apart. The plan should say how that is caught: a trap item in the golden set, allow-phrases, or a data-validation report by id of stripped readings that equal a benign-vocabulary token.

## Plan

- `Normaliser.withoutMarks(NormalisedText)`: the text with its marks dropped as the diacritics step drops them, in canonical form; the same instance when there are none. `DefaultNormaliser` answers with `Diacritics.strip` then `CaseFold.canonical`, the two calls its candidates go through. `match` and `data` ask for it and never strip marks themselves.
- `Patterns.readings(spelling, normaliser)`: the primary form (exact), then run together, without marks, and both (each derived), skipping empty and duplicate readings. The lexicon matcher indexes every reading of a term, variant and allow-phrase, and keeps a `derived` flag per pattern. A hit scores 1.0 only when the candidate is primary and the pattern is not derived; else `DERIVED_SCORE`. Merging by span is unchanged, so several readings still give one occurrence. `RestrictedNameMatcher` keeps `Patterns.of` and `flat` (T-023 decides marks there).
- Risk (a stripped reading merges a term with an innocent word): `DataSetValidator.findings()` also reports a benign token that equals a term or variant with its marks dropped, by vocabulary file, line and entry id, never the token. It compares the reading with the token's primary form. A curator answers a finding with an allow-phrase or a changed entry. Run-together readings get no finding here: a benign token that equals a multi-word term run together is proposed as a follow-up.
- Tests first: `LexiconMatcherTest` for every acceptance criterion; `DefaultNormaliserTest` for `withoutMarks`; `DataSetValidatorTest` for the new finding. `LexiconMatcherTimingTest`: give a share of the synthetic entries a mark or a space so the extra patterns are measured.
- Docs: design 5.2 (the allow-phrase paragraph, a new paragraph on readings of a spelling, the derived score, the validator in 5.3), `data/lexicon/README.md` (term column, allow-phrases), `screenwise-core/CLAUDE.md` (lexicon matching line).

## Follow-ups
