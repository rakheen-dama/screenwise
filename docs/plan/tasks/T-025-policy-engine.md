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

## Follow-ups
