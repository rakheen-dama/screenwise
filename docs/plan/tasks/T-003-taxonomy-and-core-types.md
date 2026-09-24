---
id: T-003
title: Taxonomy and core value types
phase: 0
status: in_progress
owner: agent
model: opus
depends_on: [T-001]
human_gate: false
design_refs: [docs/design/07-taxonomy.md, docs/design/02-architecture.md, docs/adr/0002-signals-separate-from-verdicts.md]
---

## Goal

The shared vocabulary of the engine as immutable Java types, so every later task speaks the same language.

## Scope

- `taxonomy`: `Category` (the 12 in section 8.1), `TargetGroup` (section 8.2), `Severity` (exists).
- `engine` values: `Signal` (source, category, optional target group, severity, score in [0,1], evidence reference), `SignalSource`, `Verdict` (ALLOW, BLOCK, REVIEW), `ReasonCode`, `Versions` (lexicon, model, policy), `ScreeningRequest` (text, text type, locale hint, profile name), `ScreeningResult`.
- Validation in compact constructors: score range, HATE_SPEECH requires a target group, non-null fields.
- Javadoc stating each contract; `package-info.java` per package.

## Out of scope

- Any matching, policy or normalisation logic. JSON mapping (T-033).

## Acceptance criteria

- [ ] Types are records, enums or sealed interfaces, immutable, with no dependency outside the JDK.
- [ ] Invalid construction is rejected with specific exceptions; boundary tests cover each rule.
- [ ] Enum constants match the design tables exactly; a test pins the names so an accidental rename fails.
- [ ] `./scripts/verify.sh` passes with core coverage gates met.

## Plan

Types (all JDK-only; no new dependencies):

- `taxonomy`: `Category` (12, table order of 8.1), `TargetGroup` (9, table order of 8.2). `Severity` unchanged.
- `engine`:
  - `SignalSource` enum, one per Tier 1 box in section 3 plus fuzzy as T-026 lists it: `RESTRICTED_NAME`, `LEXICON`, `LEXICON_FUZZY`, `MODEL`, `SIMILARITY`. Benign coverage is not a categorised signal (it has no category); it is the "uncertainty measure" of section 3 and T-010 carries it separately.
  - `EvidenceRef(String id)`: opaque, non-blank id of what fired (lexicon entry id, restricted-name id, model version). Never the matched text. Spans are T-010's to add.
  - `Signal(source, category, Optional<TargetGroup> targetGroup, severity, double score, evidence)`. Score finite and in [0,1], `-0.0` normalised to `0.0` so equality is stable. HATE_SPEECH without a target group is rejected; other categories may carry one (GBV links GENDER to VIOLENCE_OR_THREAT, section 8.2). A convenience constructor omits the target group.
  - `Verdict` enum: ALLOW, BLOCK, REVIEW. Strictness ordering is policy logic (T-025) and stays out.
  - `ReasonCode` enum, one per ordered policy rule in section 10: `RESTRICTED_NAME`, `LEXICON_SEVERE` (both named in section 4), `PAST_DECISION`, `CATEGORY_THRESHOLD`, `UNCERTAIN`. Added as a table to `docs/design/09-policy-profiles.md` so the doc stays true; the list is additive.
  - `Versions(long lexicon, String model, long policy)`: lexicon and policy at least 1, model non-blank.
  - `TextType` enum: `GROUP_NAME` only (section 2: more follow).
  - `ScreeningRequest(text, textType, Optional<Locale> localeHint, profileName)`: non-null text (length caps are per text type and belong to the API, T-012), non-blank profile name. `toString` redacts the text so an accidental log line cannot leak it.
  - `ScreeningResult(verdict, double confidence, List<Signal> signals, List<ReasonCode> reasonCodes, versions)`: confidence in [0,1]; lists defensively copied and unmodifiable; BLOCK and REVIEW need at least one reason code (ALLOW may carry one, e.g. following a past decision).
- Nulls rejected with `NullPointerException` naming the component; values with `IllegalArgumentException` naming the rule. Messages never include screened text.
- `Optional` as a record component departs from "Optional for return values only" in the coding standard; the accessor is the return value and the alternative (nullable components) is worse. Stated in Javadoc.

Tests: one `*Test` per type. Name-pinning tests for every enum (exact order). Boundary tests: score and confidence at `-Double.MIN_VALUE`, 0, 1, `Math.nextUp(1.0)`, NaN, infinities; HATE_SPEECH with and without target; each null component; blank strings; versions at 0 and 1; verdict/reason-code rule for each verdict; defensive copying and unmodifiability; redacted `toString`.

Risks: reason-code names become API contract once T-033 ships; flagged in the PR for a human to eyeball. Over-constraining `ScreeningResult` could fight T-010/T-025; the only cross-field rule is "non-ALLOW needs a reason", which the design implies.

## Follow-ups
