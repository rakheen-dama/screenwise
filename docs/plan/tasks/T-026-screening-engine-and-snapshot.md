---
id: T-026
title: "Complete the engine: signal aggregation, locale hint, hardening"
phase: 1
status: in_progress
owner: agent
model: fable
depends_on: [T-021, T-022, T-023, T-024, T-025, T-047, T-048]
human_gate: false
design_refs: [docs/design/02-architecture.md, docs/design/04-tier1-pipeline.md, docs/design/09-policy-profiles.md, docs/adr/0003-in-process-first-call.md]
---

## Goal

The skeleton engine (T-010) has the right shape. Once T-020 to T-025 have thickened each stage, bring them together: aggregate signals across candidates and sources, settle what the locale hint does, harden the snapshot lifecycle, and leave no skeleton marker behind in core.

## Scope

**Delivered by the skeleton (T-010):** `EngineSnapshot.screen` runs every stage from one snapshot read; identical signals collapse (a `LinkedHashSet`); `ScreeningEngine` swaps atomically and the concurrency test proves one set of versions per result; `ScreeningResult.normalisedText`; the golden harness runs `data/examples` in `verify`.

**Remaining:**

- Signal aggregation per category across lexicon, fuzzy, restricted, coverage and the still no-op model and similarity sources, and across candidates; replace T-025's placeholder maximum; document the combination rule in `docs/design/09-policy-profiles.md`.
- Locale hint: `ScreeningRequest.localeHint` reaches the engine (T-012). Define its effect on lexicon signals (section 5.2: weight ambiguous terms by the entry's languages, never skip a check) or record in `04-tier1-pipeline.md` that it has none until Phase 3; T-033 documents the outcome in the API. Whatever the effect, it never lowers the signal of a universal entry (`LexiconEntry.isUniversal()`, `data/lexicon/all.csv`, T-048).
- Snapshot lifecycle: builder validation errors name the component; memory footprint measured for a 50,000-entry lexicon and 2 million vocabulary tokens; swap under sustained load.
- Golden set: a `loadAll(Path)` helper (from T-005 follow-up 3) so `verify` runs every file under `data/golden-set/` through the engine at the committed baselines (`baseline.json` has no limits until H-005 lands; the synthetic example stays exact-match). The real golden set does not run through the API in e2e: real terms would land in the published DEBUG log (`docs/standards/sensitive-content.md`); say so in `docs/standards/testing-strategy.md`.
- Lexicon scores by provenance (T-021): an occurrence found only in derived candidates scores `LexiconMatcher.DERIVED_SCORE` (0.9). Fold it into the aggregation rule, and tune it on the golden set once H-005 lands. A scratch run of the drafted set after T-021 left 8 mismatches, mostly REVIEW versus BLOCK: GS-AF-0007, GS-AF-0011, GS-EN-0014, GS-EN-0015, GS-ZU-0010, GS-ZU-0011, GS-ZU-0013, GS-ZU-0014.
- Remove every `SKELETON` marker in `screenwise-core` that this task completes. `SkeletonMarkersTest` asserts the scan is not empty; relax that when the last core marker goes (T-041 may already have).

## Out of scope

- Confidence (T-025 owns it; from T-010 follow-up 1), the decision cache (T-034), per-category API scores (T-033).

## Acceptance criteria

- [ ] The golden harness passes on `data/examples` (exact match) and on every `data/golden-set/*.jsonl` at the committed baselines; the synthetic evasion cases from T-020 to T-023 pass through the full engine.
- [ ] The T-010 concurrency test passes with the full pipeline; engine p99 under 5 ms for 100 code points after warm-up, numbers in the PR.
- [ ] Memory for the reference data size is measured and reported in the PR.
- [ ] The aggregation rule and the locale-hint decision are in the design docs named above.
- [ ] No `SKELETON` marker in `screenwise-core` names a done task, and `SkeletonMarkersTest` still passes with none left.
- [ ] `./scripts/verify.sh` and `./scripts/e2e.sh` pass.

## Plan

**Aggregation (rule 4's combined score).** Candidates are already aggregated by the matchers (one signal per occurrence, across every candidate, reading and spelling), so the engine's job is across sources. In `PolicyProfile.decide`, a signal that reaches rule 4 is held against the combined score of its (category, severity) cell, not its own score:

- Sources fall into three families: lexicon (`LEXICON`, `LEXICON_FUZZY` below SEVERE), model, similarity. Within a family the cell takes the maximum: two occurrences from one matcher over the same candidates are not independent evidence, and provenance already orders them (exact 1.0, derived `DERIVED_SCORE` 0.9, fuzzy `FUZZY_SCORE` 0.75).
- Across families: noisy-OR, `1 − Π(1 − max_f)`. Independent detectors that agree corroborate; a lone family keeps its own score. In Phase 1 only the lexicon family reaches rule 4, so no verdict changes; the rule is ready for Phase 3 and tested with fake model and similarity sources.
- Restricted names (rule 1), SEVERE lexicon and near misses (rule 2), past decisions (rule 3) and coverage (rule 5) stay outside the combination. NONE-severity signals never reach it.
- Implementation: a second scan over the signals for each rule-4 signal's cell (no accumulator allocation; signals per input are few). A threshold block's confidence is the highest combined score that crossed.
- Documented in `09-policy-profiles.md` rule 4 and confidence; `PolicyProfile` Javadoc updated.

**Locale hint: no effect in Phase 1.** Recorded in `04-tier1-pipeline.md` (5.2 table and universal entries): the hint reaches the engine and the cache key, and changes no signal. Reasons: the lexicon has no field marking which entries are ambiguous, there is no reviewed golden data to tune a weight, South African names code-switch, and the hint is client-supplied (often the end user's UI language), so lowering a signal on it would open an evasion. Test: results are identical with and without any hint, universal entry included.

**Snapshot lifecycle.**
- `LexiconMatcher.build` and `RestrictedNameMatcher.build` refuse a spelling (term, variant, allow-phrase; name, alias, qualifier, exception) that normalises to nothing, naming the entry id (today: `pattern 12 is empty` from the automaton, for rows from the database that skip the loader). `SnapshotBuilder.build` prefixes each component's failure (`lexicon: `, `restricted names: `, `vocabulary: `).
- `EngineSnapshotScaleTest`: a reference snapshot (50,000 synthetic entries, 2,000 of them fuzzy; 2 million vocabulary tokens), retained heap measured and bounded, reported through `TestReporter`; single-thread engine p99 for a 100 code point name after warm-up under 5 ms (the pathological NFKD input reported); screeners run while a second reference snapshot is built and swapped in, every result consistent with its versions, latency under load reported.
- The T-010 concurrency test runs a text that exercises every stage.

**Golden set.**
- `GoldenSetLoader.loadAll(Path)`: every `*.jsonl` in a directory, sorted, ids unique across files, problems thrown by id.
- `testsupport.RepositoryData`: a snapshot of the repository's curated `data/` through the real loaders, built-in profiles.
- `CuratedGoldenSetTest`: every `data/golden-set/*.jsonl` through the engine at `baseline.json`, report to `target/golden-set/`, mismatch count published by id only.
- Synthetic evasion items GS-ZZ-0005 onward in `examples/golden-set-synthetic.jsonl` (T-020 normalisation, T-021 modes and allow-phrases, T-047 readings, T-022 fuzzy, T-023 restricted names), exact match.
- `testing-strategy.md`: the real golden set never runs through the API in e2e (real terms would reach the DEBUG log).

**Markers.** Remove the `EngineSnapshot` marker; `SkeletonMarkersTest` already passes with none (T-041).

**Risks.** Timing and heap tests flaking on CI (generous bounds, numbers reported); heap for two reference snapshots at once in Surefire's JVM; the curated set's text must never reach a message.

## Follow-ups
