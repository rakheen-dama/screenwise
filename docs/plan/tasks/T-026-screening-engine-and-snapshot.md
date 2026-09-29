---
id: T-026
title: "Complete the engine: signal aggregation, locale hint, hardening"
phase: 1
status: done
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

- [x] The golden harness passes on `data/examples` (exact match) and on every `data/golden-set/*.jsonl` at the committed baselines; the synthetic evasion cases from T-020 to T-023 pass through the full engine.
- [x] The T-010 concurrency test passes with the full pipeline; engine p99 under 5 ms for 100 code points after warm-up, numbers in the PR.
- [x] Memory for the reference data size is measured and reported in the PR.
- [x] The aggregation rule and the locale-hint decision are in the design docs named above.
- [x] No `SKELETON` marker in `screenwise-core` names a done task, and `SkeletonMarkersTest` still passes with none left.
- [x] `./scripts/verify.sh` and `./scripts/e2e.sh` pass.

Proven by: `SyntheticGoldenSetTest` (18 items, exact match, 14 of them the new evasions and traps), `CuratedGoldenSetTest` (every `data/golden-set/*.jsonl` at `baseline.json`), `ScreeningEngineTest.everySyntheticEvasionBlocksThroughTheWholeEngine`; `ScreeningEngineTest.everyResultComesWhollyFromOneSnapshotWhileSnapshotsSwap` and `EngineSnapshotScaleTest` (p99 bound, rebuild and swap under load); the heap bound in `EngineSnapshotScaleTest`; `09-policy-profiles.md` *Signal aggregation* with `PolicyProfileTest.RuleFourThresholds`, `04-tier1-pipeline.md` *The locale hint* with `ScreeningEngineTest.theLocaleHintChangesNoResult`; `SkeletonMarkersTest` with no core marker left. e2e: the local Docker daemon hung (as in T-047); CI's e2e job passed on PR #56.

## Plan

**Aggregation (rule 4's combined score).** Candidates are already aggregated by the matchers (one signal per occurrence, across every candidate, reading and spelling), so the engine's job is across sources. First draft: maximum within a source family, noisy-OR across families. The architect's challenge changed it to **the maximum per category and severity, stated as final**: a calibrated model gives clean text small scores in every category, so noisy-OR would let a model at 0.3 lift a fuzzy HIGH hit (0.75) into a block; the sources are not independent (a classifier learns from the lexicon's terms); and a combined score that is not calibrated breaks threshold tuning (section 13). No code change in `decide`; tests with fake model and similarity signals pin that a low score neither lifts nor lowers another source's, a high one crosses alone, repeated hits do not escalate and severities stay apart. Documented in `09-policy-profiles.md` (*Signal aggregation*), with the provenance scores folded in; revisit by ADR in Phase 3.

**Locale hint: no effect in Phase 1.** Recorded in `04-tier1-pipeline.md` (5.2 table, universal entries, *The locale hint*) and `03-api.md`: the hint reaches the engine and the cache key, and changes no signal. Reasons: the lexicon has no field marking which entries are ambiguous, there is no reviewed golden data to tune a weight, South African names code-switch, and the hint is client-supplied (often the end user's UI language), so lowering a signal on it would open an evasion. Test: results are identical with and without any hint, universal entry included.

**Snapshot lifecycle.**
- `LexiconMatcher.build` and `RestrictedNameMatcher.build` refuse a spelling (term, variant, allow-phrase; name, alias, qualifier, exception) that normalises to nothing, naming the entry id and field, never the value (before: `pattern 12 is empty` from the automaton, for rows from the database that skip the loader). `SnapshotBuilder.build` prefixes the component (`lexicon: `, `restricted names: `). A vocabulary token that normalises to nothing stays left out, not refused: one bad token among millions should not fail a reload.
- `EngineSnapshotScaleTest`: a reference snapshot built once per class (50,000 synthetic entries, 2,000 of them fuzzy; 1,000 restricted names; 2 million vocabulary tokens), retained heap measured and loosely bounded (about twice the measurement), reported through `TestReporter`; single-thread engine p99 for a 100 code point name after warm-up under 5 ms (the costliest NFKD input, now shared from `testsupport.StressInputs`, reported only); screeners run while a second reference snapshot is built and swapped in, every result consistent with its versions, latency under load reported and never bounded.

**Golden set.**
- `GoldenSetLoader.loadAll(Path)`: every `*.jsonl` in a directory, sorted, ids unique across files, problems thrown by id.
- `testsupport.RepositoryData`: a snapshot of the repository's curated `data/` through the real loaders, built-in profiles.
- `CuratedGoldenSetTest`: every `data/golden-set/*.jsonl` through the engine at `baseline.json`, report to `target/golden-set/`, mismatch count published by id only.
- Synthetic evasion items GS-ZZ-0005 onward in `examples/golden-set-synthetic.jsonl` (T-020 normalisation, T-021 modes and allow-phrases, T-047 readings, T-022 fuzzy, T-023 restricted names, T-048 near miss), exact match; and the `SyntheticTokens` obfuscation lists through the whole engine.
- `testing-strategy.md`: the real golden set never runs through the API in e2e (real terms would reach the DEBUG log).

**Markers.** Remove the `EngineSnapshot` marker; `SkeletonMarkersTest` already passes with none (T-041).

**Risks.** Timing and heap tests flaking on CI (generous bounds, numbers reported); heap for two reference snapshots at once in Surefire's JVM; the curated set's text must never reach a message.

## Follow-ups

Proposed, none blocks this task:

1. **Tag the scale and timing tests.** `EngineSnapshotScaleTest`, `LexiconMatcherTimingTest` and `NormalisationTimingTest` take about 78 s of the core suite's 87 s. A JUnit tag that `verify --fast` excludes (and `verify` and CI keep) would restore the inner loop.
2. **Keep every timing test's numbers.** Surefire drops `TestReporter` entries in this build, so the figures of `LexiconMatcherTimingTest` and `VocabularyIndexScaleTest` land nowhere; write them under `target/measurements/` as `EngineSnapshotScaleTest` now does.
3. **Decision-cache key and the locale hint (T-034's).** The hint is in the cache key and the decision-id derivation while it changes nothing, so it only splits the cache. Leave it (it is right the day the hint gains an effect) or drop it; an owner's call, harmless either way.
4. **Tune on the golden set once H-005 lands.** The curated run gives 13 mismatches of 96, by id: verdict GS-AF-0007, GS-AF-0011, GS-EN-0014, GS-EN-0015, GS-EV-0006, GS-ZU-0011, GS-ZU-0013, GS-ZU-0014 (the tuning questions T-021 and T-045 named); an unexpected category only GS-AF-0001, GS-AF-0002, GS-AF-0013, GS-EV-0008, GS-ZU-0010. `DERIVED_SCORE`, `FUZZY_SCORE` and the `baseline.json` limits are set then, with a human.
5. **Revisit rule 4's combination in Phase 3** by ADR, measured on the golden set, when a model and similarity signals exist.

