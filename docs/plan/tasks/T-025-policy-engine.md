---
id: T-025
title: "Policy engine: profiles, ordered rules, two thresholds, confidence"
phase: 1
status: in_progress
owner: agent
model: fable
depends_on: [T-015]
human_gate: false
design_refs: [docs/design/09-policy-profiles.md, docs/adr/0002-signals-separate-from-verdicts.md]
---

## Goal

Turn signals into ALLOW, BLOCK or REVIEW exactly as section 10 describes, from a versioned, validated profile model, with a defined confidence.

## Scope

**Delivered by the skeleton (T-010):** `PolicyProfile(name, version, minimumCoverage)` with `decide(PolicyInput)` returning `PolicyDecision(verdict, confidence, reasonCodes)`; rules 1, 2 and 5, and a fixed stand-in for rule 4 (a HIGH lexicon hit blocks with `CATEGORY_THRESHOLD`); strictest verdict wins and every rule that reached it adds its code; the built-in `default` profile (version 1, coverage 0.6); confidence as a stand-in (1.0 for a block, else the coverage ratio). The `policy_profile` table exists and is empty (T-011).

**Remaining (core only; loading profiles from the table is T-043):**

- Profile model as data: per category (and target group where it matters) two thresholds on the combined score by severity, expressed so the three example profiles in section 10 can be written; the five ordered rules; uncertainty-rule parameters (minimum coverage, model-confidence threshold). Records with a builder; validation at construction (thresholds ordered, every category covered, unknown categories rejected) with messages that name the field, never a value.
- Rule 3 (an exact match to a past human decision follows it) evaluated over the similarity signal source. In Phase 1 the no-op `ExemplarSimilarity` produces none, so the rule is inert but tested with a synthetic signal.
- Rule 4 over a per-category combined score. T-025 defines the `PolicyInput` shape and a simple combination (maximum per category); T-026 replaces the combination and documents it.
- Rule 1 skips a verified-owner claim carried by `PolicyInput` (with T-023, whichever lands first).
- Confidence: one documented, tested definition, and `ScreeningResult`'s Javadoc points here. This is the only home for confidence (T-026's duplicate is dropped; from T-010 follow-up 1).
- Three built-in profiles (`default`, `strict`, `lenient`) as core constants, marked placeholders to tune. T-043 stores them as data.
- ArchUnit rule with a fixture: `match`, `normalise` and `vocab` never depend on `Verdict`, `PolicyDecision` or the `policy` package (ADR 0002, signals separate from verdicts).

## Out of scope

- Loading profiles from `policy_profile`, their JSON form, hot reload on activation, exposing them in `/actuator/info` (T-043).
- Threshold tuning on real data (section 13; Phase 3).

## Acceptance criteria

- [ ] Boundary tests: just below, at and just above each threshold; rule order proven with conflicting signals; strictest verdict wins.
- [ ] Each row of the example-profile table in section 10 is a test (`default`, `strict`, `lenient` against PROFANITY LOW and HIGH, HATE_SPEECH by severity, coverage thresholds).
- [ ] The uncertainty rule sends low-coverage, low-signal input to REVIEW; rule 3 follows a synthetic past-decision signal with `PAST_DECISION`.
- [ ] A restricted-name hit blocks unless a verified-owner claim covers it; the skip is recorded.
- [ ] Confidence is defined in `docs/design/09-policy-profiles.md` and tested at its boundaries; evaluation is pure and allocation-light.
- [ ] Invalid profiles fail to build with precise messages that never echo a value.
- [ ] ArchUnit rule (stages never depend on verdicts) with a fixture that proves it fails.
- [ ] Every `SKELETON` marker in `screenwise-core` naming T-025 is removed (the one in `SnapshotReloader` is T-043's); `./scripts/verify.sh` passes.

## Plan

**Model (core `policy` package, records with a builder, validated at construction):**

- `Thresholds(OptionalDouble review, OptionalDouble block)`: two thresholds on a combined score in [0, 1]. A score at or above `review` sends the category to REVIEW; at or above `block` blocks; an absent threshold never fires, so `Thresholds.NONE` is "always pass". Invariant `review <= block`. Factories `of(review, block)`, `reviewFrom(x)`, `blockFrom(x)`.
- `SeverityThresholds(Map<Severity, Thresholds>)`: thresholds by severity; a missing severity passes; `NONE` may not have thresholds (a clean signal never decides).
- `CategoryRule(SeverityThresholds defaults, Map<TargetGroup, SeverityThresholds> byTargetGroup)`: per category, with optional target-group overrides (hate speech by protected ground). Lookup is `EnumMap` reads, no allocation.
- `Uncertainty(double minimumCoverage, double modelConfidence)`: rule 5's parameters.
- `PolicyProfile(String name, long version, Map<Category, CategoryRule> rules, Uncertainty uncertainty)`: rules for every category except `RESTRICTED_NAME` (rule 1 owns it; a rule for it is rejected). `PolicyProfile.builder(name, version)`. Unknown category names can only arrive through T-043's parser, since `Category` is an enum; the constructor rejects a missing or extra category by name.
- `PolicyInput(signals, coverage, Set<String> verifiedOwnerClaims)`: claims are restricted-name ids; a two-argument constructor keeps the skeleton's shape for T-023 to extend.
- `PolicyDecision(verdict, confidence, reasonCodes, List<EvidenceRef> claimedRestrictedNames)`: the skip is recorded; a three-argument constructor keeps the skeleton's shape.
- Built-ins `PolicyProfile.defaultProfile()`, `strictProfile()`, `lenientProfile()` and `builtIn()`, from the section 10 table, marked placeholders. Categories the table does not name get a pattern: profanity-like (PROFANITY, INSULT, SEXUAL, GRAPHIC) follows the PROFANITY column; the rest follow the HATE_SPEECH column. Placeholder bands: a "Block" cell is review from 0.5 and block from 0.8; a "Review" cell is review from 0.5; model confidence 0.9.

**Rules in `decide`, one pass over the signals, primitives only until the decision is built:**

1. `RESTRICTED_NAME` source: blocks unless its evidence id is claimed; a claimed hit is recorded and takes no further part (rule 4 skips the `RESTRICTED_NAME` category).
2. `LEXICON` or `LEXICON_FUZZY` at SEVERE: blocks.
3. `SIMILARITY` at score exactly 1.0 is an exact match to a past human decision: severity NONE means the human allowed, anything else means they blocked. It outranks rules 4 and 5 (that is what "follows that decision" means) but not rules 1 and 2. Two exact matches that disagree: block wins. Non-exact similarity signals go to rule 4.
4. Every other signal: combined score is the maximum per category and severity (T-026 replaces this); compared with the profile's thresholds for its category, target group and severity.
5. Coverage below `minimumCoverage` and no `MODEL` signal at or above `modelConfidence`: REVIEW.

Strictest verdict wins; every rule that reached it adds its code. A past ALLOW pre-empted by rule 1 or 2 adds no code.

**Confidence (documented in section 10, `ScreeningResult` points there):**

- BLOCK by rule 1, 2 or 3: 1.0. BLOCK by rule 4 alone: the highest score that crossed a block threshold.
- ALLOW by rule 3: 1.0.
- ALLOW or REVIEW otherwise: the engine's grasp of the text, the larger of the coverage ratio and the best confident model score. So an ALLOW is never below `minimumCoverage`, and a REVIEW says how much of the text was understood.

**ArchUnit:** `STAGES_NEVER_DEPEND_ON_VERDICTS`, parameterised by root like `packagesFreeOfCycles`, over `data`, `match`, `normalise` and `vocab`: no dependency on `Verdict`, `PolicyDecision` or `..policy..`. Fixture `archfixture/stages/match/ReturnsVerdict`.

**Tests:** `ThresholdsTest`, `SeverityThresholdsTest`, `CategoryRuleTest`, `PolicyProfileValidationTest` (messages name fields, never values), `PolicyProfileTest` rewritten: boundaries (0.49/0.5/0.51, 0.79/0.8/0.81), rule order with conflicting signals, strictest wins, each table row as a parameterised case for all three profiles, rule 3 synthetic signal both ways, verified-owner skip, confidence boundaries, an allocation-light check (no stream, no boxing: by inspection and a loop-based timing sanity test is not needed).

**Docs:** section 10 gains the model, the boundary semantics, the placeholder combination, the rule 3 convention, the rule 5 model clause, the claim skip and the confidence definition. `screenwise-core/CLAUDE.md` gets one line on the policy package. `ScreeningResult` Javadoc points at section 10.

**Risks:** `ScreeningEngineTest` builds a profile with the old three-argument constructor (update); e2e `screen.spec` expects `CATEGORY_THRESHOLD` on the HIGH fixture, unchanged under the default profile. Serving `strict` and `lenient` from the snapshot stays T-043's.

## Follow-ups
