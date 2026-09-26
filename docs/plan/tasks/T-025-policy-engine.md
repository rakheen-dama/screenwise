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

- [x] Boundary tests: just below, at and just above each threshold; rule order proven with conflicting signals; strictest verdict wins. (`ThresholdsTest`, `PolicyProfileTest.RuleFourThresholds`, `RuleOrderAndStrictestVerdict`)
- [x] Each row of the example-profile table in section 10 is a test (`default`, `strict`, `lenient` against PROFANITY LOW and HIGH, HATE_SPEECH by severity, coverage thresholds). (`eachRowOfTheExampleTableHolds`, `theCoverageThresholdIsInclusive`)
- [x] The uncertainty rule sends low-coverage, low-signal input to REVIEW; rule 3 follows a synthetic past-decision signal with `PAST_DECISION`. (`RuleFiveUncertainty`, `RuleThreePastDecisions`)
- [x] A restricted-name hit blocks unless a verified-owner claim covers it; the skip is recorded. (`RuleOneRestrictedNames`: claim and permission both required, `claimedRestrictedNames`)
- [x] Confidence is defined in `docs/design/09-policy-profiles.md` and tested at its boundaries; evaluation is pure and allocation-light. (section 10 "Confidence"; `decide` runs on locals and allocates the decision, its code list and, only when a claim is honoured, one list)
- [x] Invalid profiles fail to build with precise messages that never echo a value. (`PolicyProfileValidationTest`, `ThresholdsTest`, `SeverityThresholdsTest`, `UncertaintyTest`)
- [x] ArchUnit rule (stages never depend on verdicts) with a fixture that proves it fails. (`STAGES_NEVER_DEPEND_ON_VERDICTS`; `ArchitectureRulesTest.stagesRule*`)
- [x] Every `SKELETON` marker in `screenwise-core` naming T-025 is removed (the one in `SnapshotReloader` is T-043's); `./scripts/verify.sh` passes.

## Plan

Challenged by the `architect` subagent before coding; its changes are marked *(architect)*.

**Model (core `policy` package, records with a builder, validated at construction):**

- `Thresholds(double review, double block)`: two thresholds on a combined score in [0, 1]. A score above `review` sends the category to REVIEW; above `block` blocks; at a threshold the lenient side applies, so 1.0 means never (scores never exceed 1.0) and `Thresholds.PASS` is `(1.0, 1.0)`. Invariant `review <= block`. *(architect: exclusive on plain doubles instead of `OptionalDouble` with absent = never; T-043's JSON is then two required numbers per severity.)*
- `SeverityThresholds(Map<Severity, Thresholds>)`: thresholds for LOW, MEDIUM, HIGH and SEVERE, all four required so a mistyped key cannot silently pass; NONE never has thresholds. Factories `all(Thresholds)`, `from(Severity floor, Thresholds band)` (the band at and above the floor, PASS below) and `of(low, medium, high, severe)`. *(architect: require every severity.)*
- `Uncertainty(double minimumCoverage, double modelConfidence)`: rule 5's parameters. A model is confident when its certainty, `max(score, 1 - score)`, reaches `modelConfidence`, so a confidently clean model counts. *(architect: the plan's "score at or above the threshold" only ever matched a model that had already blocked.)*
- `PolicyProfile(String name, long version, Map<Category, SeverityThresholds> rules, Uncertainty uncertainty, Set<String> verifiedOwners)`: rules for every category except `RESTRICTED_NAME` (rule 1 owns it; a rule for it is rejected); `verifiedOwners` is section 8's allow-list of restricted-name ids the profile permits a claim for. `PolicyProfile.builder(name, version)`. Unknown category names can only arrive through T-043's parser, since `Category` is an enum; the constructor rejects a missing or extra category by name. Rule maps are stored as unmodifiable `EnumMap`s so lookups are array reads and equality stays structural. *(architect: verified owners on the profile, per section 8.)*
- `PolicyInput(signals, coverage, Set<String> verifiedOwnerClaims)`: claims are restricted-name ids; a two-argument constructor keeps the skeleton's shape for T-023 to extend.
- `PolicyDecision(verdict, confidence, reasonCodes, List<EvidenceRef> claimedRestrictedNames)`: the skip is recorded; a three-argument constructor keeps the skeleton's shape.
- `SignalSource.PAST_DECISION`: the similarity stage's exact match to a past human decision, kept apart from `SIMILARITY` so rule 3 never rests on a floating-point score being exactly 1.0. Severity NONE means the human allowed; anything else, the category and severity they assigned. Additive; the column is text. *(architect.)*
- Built-ins `PolicyProfile.defaultProfile()`, `strictProfile()`, `lenientProfile()` and `builtIn()`, from the section 10 table, marked placeholders. Categories the table does not name get a pattern: profanity-like (PROFANITY, INSULT, SEXUAL, GRAPHIC) follows the PROFANITY column; the rest follow the HATE_SPEECH column; the full table goes into section 10 and one non-blocking inbox item asks a human to confirm the grouping. Placeholder bands: a "Block" cell is review above 0.5 and block above 0.8; a "Review" cell is review above 0.5; model confidence 0.9.
- Target-group overrides: dropped; no example profile needs one and nothing defines "where it matters". Under Follow-ups. *(architect.)*

**Rules in `decide`, one pass over the signals on locals (no per-category accumulator: the maximum per category crosses a threshold exactly when some signal does, so T-026 replaces the combination without touching the loop):**

1. `RESTRICTED_NAME` source: blocks unless its evidence id is both claimed by the request and in the profile's `verifiedOwners`; a skipped hit is recorded and takes no further part. Rule 4 ignores the `RESTRICTED_NAME` category from any source.
2. `LEXICON` or `LEXICON_FUZZY` at SEVERE: blocks.
3. `PAST_DECISION`: follows the human. It outranks rules 4 and 5 (that is what "follows that decision" means) but not rules 1 and 2. Two exact matches that disagree: block wins.
4. Every other signal (including `SIMILARITY` and `MODEL`): its score against the profile's thresholds for its category and severity.
5. Coverage below `minimumCoverage` and no confident `MODEL` signal: REVIEW.

Strictest verdict wins; every rule that reached it adds its code. A past ALLOW pre-empted by rule 1 or 2 adds no code.

**Confidence (documented in section 10, `ScreeningResult` points there):**

- BLOCK, or ALLOW by rule 3: the highest score among the signals that produced the verdict (a restricted name and an exact past decision score 1.0 by construction; a fuzzy SEVERE hit reports its own score).
- Otherwise (ALLOW or REVIEW): the engine's grasp of the text, the larger of the coverage ratio and the certainty of the most certain confident model. An ALLOW is therefore never below `minimumCoverage`; for a REVIEW the number says how much of the text was understood, not how sure the review is.

**ArchUnit:** done. `STAGES_NEVER_DEPEND_ON_VERDICTS` over `data`, `match`, `normalise` and `vocab` (no `Verdict`, no `..policy..`), fixtures `archfixture/stages/match/ReturnsVerdict` and `archfixture/stages/vocab/UsesPolicy`.

**Tests:** `ThresholdsTest`, `SeverityThresholdsTest`, `UncertaintyTest`, `PolicyProfileValidationTest` (messages name fields, never values), `PolicyProfileTest` rewritten: boundaries (0.49/0.5/0.51, 0.79/0.8/0.81), rule order with conflicting signals, strictest wins, each table row as a parameterised case for all three profiles, rule 3 synthetic signal both ways, verified-owner skip (claim alone, allow-list alone, both), confidence boundaries.

**Docs:** section 10 gains the model, the boundary semantics, the placeholder combination, the rule 3 convention, the rule 5 model clause, the claim skip, the confidence definition and the full built-in table. `screenwise-core/CLAUDE.md` gets one line on the policy package. `ScreeningResult` Javadoc points at section 10. `Checks` becomes public so `policy` shares the unit-interval check.

**Risks:** `ScreeningEngineTest` builds a profile with the old three-argument constructor (update); e2e `screen.spec` expects `CATEGORY_THRESHOLD` on the HIGH fixture, unchanged under the default profile. Serving `strict` and `lenient` from the snapshot stays T-043's.

## Follow-ups

- **T-023 / T-026:** `PolicyDecision.claimedRestrictedNames` is not yet carried into `ScreeningResult`; T-023's criterion "the skip is visible in the result's evidence" needs a component there, and `ScreeningRequest` needs the claimed ids for `EngineSnapshot` to pass into `PolicyInput`.
- **T-043:** `Thresholds`, `SeverityThresholds`, `Uncertainty` and `verifiedOwners` are the JSON shape; two required numbers per severity, no nulls. The seeded rows must equal `PolicyProfile.builtIn()` by record equality (rule maps are `EnumMap`s, `-0.0` is normalised).
- **Target-group overrides** in a category's thresholds (the scope's "and target group where it matters") were dropped: no example profile needs one and nothing defines where it matters. When a profile does, add an optional `Map<TargetGroup, SeverityThresholds>` to the category rule and one JSON key.
- **Phase 3 (similarity):** the exemplar stage must emit `SignalSource.PAST_DECISION` for an identical normalised text and decide which `Category` an allowed exemplar carries; the inbox asks whether a past ALLOW is profile-independent.
- **Inbox:** the category grouping of the built-ins and the meaning of a verified-owner claim are open questions from this task; neither blocks.
