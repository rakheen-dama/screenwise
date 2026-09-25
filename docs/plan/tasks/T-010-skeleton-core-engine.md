---
id: T-010
title: "Skeleton 1 of 6: core engine end to end on synthetic tokens"
phase: 1
status: in_progress
owner: agent
model: fable
depends_on: [T-003, T-004, T-005]
human_gate: false
design_refs: [docs/design/02-architecture.md, docs/design/04-tier1-pipeline.md, docs/design/09-policy-profiles.md, docs/adr/0002-signals-separate-from-verdicts.md, docs/adr/0003-in-process-first-call.md, docs/adr/0008-walking-skeleton-first.md]
---

## Goal

The whole Tier 1 shape in `screenwise-core`, each stage as thin as it can be while still real: `ScreeningEngine.screen(request)` returns a verdict with reason codes and versions from an immutable `EngineSnapshot`. Later tasks thicken each stage; none of them should need to change the shape.

## Scope

- `normalise`: a `Normaliser` interface producing `List<NormalisedText>` (candidate plus offset map). One implementation with two steps: NFKC and `Locale.ROOT` case folding. Multi-candidate steps come in T-020.
- `match`: `LexiconMatcher` over an Aho-Corasick automaton built from `LexiconEntry` rows, WHOLE_WORD mode only, exact matches only, emitting `Signal`s with entry id and span. Modes, allow-phrases and fuzzy come in T-021 and T-022.
- `match`: `RestrictedNameMatcher` with EXACT rule only (T-023 completes it).
- `vocab`: `BenignVocabulary` as a hash set with a coverage signal (T-024 completes it).
- `policy`: `PolicyProfile` with the five rules in order but only rules 1, 2 and 5 active: restricted name blocks, any HIGH or SEVERE lexicon hit blocks, coverage below a threshold reviews; otherwise allow. Thresholds and calibration come in T-025.
- `engine`: `EngineSnapshot` (all of the above plus `Versions`), `SnapshotBuilder` from the T-004 loaders, `ScreeningEngine` holding an `AtomicReference<EngineSnapshot>` with `swap`, and no-op `ModelScorer` and `ExemplarSimilarity` extension points.
- Every placeholder carries a comment `// SKELETON: completed by T-0xx`.
- Golden-set harness (T-005) runs `data/examples/golden-set-synthetic.jsonl` through the real engine in `verify`.

## Acceptance criteria

- [ ] The four synthetic golden items produce their expected verdicts (ALLOW for known-benign, BLOCK for the HIGH term, BLOCK for the restricted name, REVIEW for unknown tokens).
- [ ] Concurrency test: continuous screening while snapshots swap; every result carries exactly one snapshot's versions.
- [ ] Core stays pure Java (ArchUnit) and meets its coverage gate.
- [ ] Every `SKELETON` comment names an existing task id (a test greps for them and checks against `docs/plan/tasks`).

## Plan

**Scope change, approved by the owner (2026-09-25).** Two of the four synthetic golden items cannot pass with the scope above: GS-ZZ-0002 (`zzb4dw0rd`) needs leetspeak folding, and GS-ZZ-0003 (`zzagency official grants`) needs the CONTAINS_WITH_QUALIFIER rule. T-012's e2e spec also expects all four. The owner chose to widen minimally rather than pin the gaps:

- The normaliser gets a third, fixed step: unambiguous digit-to-letter folding (`0`→o, `3`→e, `4`→a, `5`→s, `7`→t), emitted as a second candidate when it changes anything. No `1`, no symbols, no multiple readings. `// SKELETON: completed by T-020`.
- `RestrictedNameMatcher` implements all three rules on whole words, on the primary candidate only, without exceptions or verified-owner claims. `// SKELETON: completed by T-023`.
- ADR 0008's "two-step normalisation and exact matching" sentence is amended in this PR to say so.

**Packages and types** (public surface small; everything else package-private)

- `normalise`: `Normaliser` (interface: `List<NormalisedText> normalise(String)`, first candidate is primary), `NormalisedText` (candidate plus code-point offset map to the original), `DefaultNormaliser` (NFKC, `Locale.ROOT` lower case, digit folding). Offsets are per combining sequence, since NFKC composes marks onto their base. `Words` (word = maximal run of letters or digits) `// SKELETON: completed by T-024` (tokeniser).
- `match`: `LexiconMatcher` over a code-point Aho-Corasick automaton (sorted `int[]` transitions, no boxing), built from normalised term and variants of ACTIVE entries. Every entry matches WHOLE_WORD whatever its mode; no fuzzy, no allow-phrases (`SKELETON` T-021, T-022). Returns `LexiconMatch(entry, start, end)` in original-text code points, with `toSignal()` (source LEXICON, score 1.0, evidence = entry id). `RestrictedNameMatcher` returns `RestrictedNameMatch` likewise (category RESTRICTED_NAME, severity SEVERE, score 1.0).
- `vocab`: `VocabularyIndex` (hash set of normalised tokens from `data.BenignVocabulary` files) and `Coverage(tokens, known)` with `ratio()`; zero tokens is ratio 0, so empty or symbol-only input is uncertain. Coverage is not a `Signal` (see `SignalSource`), so it travels beside the signals. `// SKELETON: completed by T-024`.
- `policy`: `PolicyProfile(name, version, minimumCoverage)` with `decide(signals, coverage)` returning `PolicyDecision(verdict, confidence, reasonCodes)`. Rules evaluated in order; the strictest verdict wins; only rules that produced the final verdict add a code. Rule 1: any RESTRICTED_NAME signal → BLOCK. Rule 2: SEVERE lexicon hit → BLOCK, `LEXICON_SEVERE`. HIGH lexicon hit → BLOCK with `CATEGORY_THRESHOLD`, a fixed stand-in for the default profile's rule-4 row (design §10: PROFANITY HIGH blocks), so no reason code lies. Rule 5: coverage below `minimumCoverage` and no confident model → REVIEW, `UNCERTAIN`. Rules 3 and 4 absent. Built-in `default` profile (version 1, coverage 0.6). Confidence: 1.0 for a rule-1/2 block, otherwise the coverage ratio. All `// SKELETON: completed by T-025` (confidence by T-026).
- `engine`: `ModelScorer` and `ExemplarSimilarity` interfaces with no-op implementations (`ModelScorer.NONE` has version `none`). `EngineSnapshot` (normaliser, matchers, vocabulary, profiles by name, lexicon version, model, similarity) with `screen(request)`, so one snapshot read produces one result with one set of versions. `SnapshotBuilder` reads the T-004 loaders from `Reader`s. `ScreeningEngine` holds `AtomicReference<EngineSnapshot>` with `screen`, `current` and `swap`. Unknown profile → `IllegalArgumentException` naming the profile. The lexicon version identifies the whole data set (lexicon, restricted names, vocabulary). Signals are deduplicated by source and evidence id across candidates `// SKELETON: completed by T-026`.

**Tests (written first)**

- Normaliser: NFKC (full-width, ligature), root-locale lower case (Turkish dotted I), combining marks, surrogate pairs, digit folding and when it adds a candidate, offset map back to the original, empty input.
- Aho-Corasick: overlapping patterns, pattern inside pattern, shared suffixes (fail links), non-BMP code points; matcher: whole-word only (innocent-word traps from `SyntheticTokens`), variants, inactive entries ignored, spans in original coordinates.
- Restricted: each rule, alias, qualifier missing, whole-word rule inside a longer word.
- Coverage: all known, none known, mixed, empty.
- Policy: each rule alone, rule order with conflicting signals, strictest wins, reason codes only from the deciding level, coverage boundary (just below, at, above 0.6).
- Engine: golden harness over `data/examples` with `assertNoMismatches`; builder from the example files; concurrency test (screening threads while another thread swaps between two snapshots with different lexicon versions; every result's versions equal one snapshot's, and the set seen is a subset of the two); unknown profile.
- `SkeletonMarkersTest`: scans `screenwise-core/src/main` for `SKELETON: completed by T-xxx` and checks each id has a file in `docs/plan/tasks`.

**Architect review (proceed with changes), all adopted**

1. Orchestration (`ScreeningEngine`, `EngineSnapshot`, `SnapshotBuilder`, `ModelScorer`, `ExemplarSimilarity`) lives in the root package `za.co.screenwise.core`; `engine` stays the contract package, so there is no cycle. A new ArchUnit rule keeps core's packages free of cycles.
2. `SnapshotBuilder` takes parsed records (T-011 reads rows from Postgres), not `Reader`s; terms and names go through the same `Normaliser` as input.
3. `ScreeningResult` gains `normalisedText` (the primary candidate; T-011 stores it and T-012 keys the cache on it), left out of `toString`.
4. HIGH blocking is a skeleton rule 4 in fourth position with `CATEGORY_THRESHOLD`; rule 2 is SEVERE only. Every rule whose outcome equals the final verdict adds its code. `e2e/tests/api/screen.spec.ts` asserts `LEXICON_HIGH`, which is not a code; fixed here. Confidence is marked for T-025.
5. `PolicyProfile.decide(PolicyInput)`, so the verified-owner claim (T-023/T-025) is an added component.
6. Spans stay out of `Signal` for now; T-021 adds them to evidence (noted on `toSignal()`).
7. The in-house automaton is the decision: no core dependency, no ADR; T-021 need not revisit it.
8. The concurrency test asserts both snapshots' versions were seen; `ScreeningEngine` takes its first snapshot in the constructor; `CONTAINS_WORD` matches multi-word names as a whole-word phrase.

**Risks**

- Package cycle: `engine` holds the value types (T-003) and the orchestration, so `engine` ↔ `match`/`policy` depend on each other. See the architect's review below.
- Coverage gate at 90/85 with new branches: keep the code small and test each branch.
- Offset map through NFKC is only exact per combining sequence; T-020 owns the full property.

## Follow-ups

- T-026 lists "Confidence: a documented, tested definition", but `ScreeningResult`'s Javadoc and T-025's criteria give confidence to T-025. The skeleton marks it for T-025; whoever plans T-025/T-026 should drop the duplicate from T-026.
- T-011/T-012 will put `SKELETON` markers in `screenwise-app`; `SkeletonMarkersTest` scans core only. Extend the scan (or add an app twin) in T-011.
- T-012 must check the requested policy profile against the snapshot's profiles before anything logs it: `EngineSnapshot.screen` puts the requested name in its exception message.
- T-020: digit folding also rewrites number-only words (`2024` becomes a letter string). That is harmless under whole-word matching, but the multi-candidate step should decide whether numbers are folded at all.
