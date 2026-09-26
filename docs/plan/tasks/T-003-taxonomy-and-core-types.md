---
id: T-003
title: Taxonomy and core value types
phase: 0
status: done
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

- [x] Types are records, enums or sealed interfaces, immutable, with no dependency outside the JDK. Immutability: `ScreeningResultTest.listsAreCopiedAndUnmodifiable`; JDK-only: ArchUnit allowlist `ArchitectureRules.CORE_DEPENDS_ONLY_ON_THE_JDK` applied in `CoreArchitectureTest`, proven to fail by `ArchitectureRulesTest.jdkOnlyRuleRejectsALibraryTheDenylistDoesNotName` (renamed in T-020 to `CORE_DEPENDS_ONLY_ON_NAMED_LIBRARIES` and `allowlistRejectsALibraryItDoesNotName` when the owner allowed libraries in core) (a fixture the `CORE_IS_PURE_JAVA` denylist lets through).
- [x] Invalid construction is rejected with specific exceptions; boundary tests cover each rule. `SignalTest`, `ScreeningResultTest`, `ScreeningRequestTest`, `VersionsTest`, `EvidenceRefTest`: NPE naming the component for each null, IAE naming the rule for score/confidence at `-Double.MIN_VALUE`, `nextUp(1.0)`, NaN and infinities, HATE_SPEECH without target, blank strings, versions below 1, BLOCK/REVIEW without a reason code.
- [x] Enum constants match the design tables exactly; a test pins the names so an accidental rename fails. `CategoryTest`, `TargetGroupTest`, `SeverityTest`, `EnumNamesTest` pin names and order as strings.
- [x] `./scripts/verify.sh` passes with core coverage gates met. 117 core tests, "All coverage checks have been met".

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
  - `ScreeningRequest(text, textType, Optional<Locale> localeHint, policyProfile)` (the API's field name): non-null text (length caps are per text type and belong to the API, T-012), non-blank profile name. `toString` redacts the text so an accidental log line cannot leak it.
  - `ScreeningResult(verdict, double confidence, List<Signal> signals, List<ReasonCode> reasonCodes, versions)`: confidence in [0,1]; lists defensively copied and unmodifiable; reason codes deduplicated and sorted into rule order; BLOCK and REVIEW need at least one reason code (ALLOW may carry one, e.g. following a past decision).
- Nulls rejected with `NullPointerException` naming the component; values with `IllegalArgumentException` naming the rule. Messages never include screened text.
- `Optional` as a record component departed from "Optional for return values only"; the accessor is the return value and the alternative (nullable components) is worse. The coding standard now states this exception.

Tests: one `*Test` per type. Name-pinning tests for every enum (exact order). Boundary tests: score and confidence at `-Double.MIN_VALUE`, 0, 1, `Math.nextUp(1.0)`, NaN, infinities; HATE_SPEECH with and without target; each null component; blank strings; versions at 0 and 1; verdict/reason-code rule for each verdict; defensive copying and unmodifiability; redacted `toString`.

Risks: reason-code names become API contract once T-033 ships; flagged in the PR for a human to eyeball. Over-constraining `ScreeningResult` could fight T-010/T-025; the only cross-field rule is "non-ALLOW needs a reason", which the design implies.

## Follow-ups

Foreseeable additions to these records, by the task that needs them. Each is additive, and none is T-003's to decide:

1. **T-010: coverage or uncertainty on `ScreeningResult`.** Benign coverage has no category, so it cannot be a `Signal`. Section 3 still lists it among what the engine produces, and rule 5 and replay need it. T-010 should add it as its own component (for example a `double coverage` in [0,1]).
2. **T-010: spans on `EvidenceRef`.** T-010's lexicon matcher emits "entry id and span", and the data model stores spans. Add a code-point span to the evidence and keep it out of API responses.
3. **T-025: verified-owner claim on `ScreeningRequest`.** Rule 1 and T-025's third criterion need to know that the client asserted ownership of a restricted name. What counts as a claim is a product decision; raise it in the inbox if the design does not settle it by then.
4. **T-010: HIGH lexicon hits should use `CATEGORY_THRESHOLD`.** Rule 2 in the skeleton blocks on any HIGH or SEVERE hit. Only SEVERE hits should report `LEXICON_SEVERE`.
5. **T-011: `Versions` needs lexicon and policy versions of at least 1.** A snapshot built from an empty `lexicon_version` table fails, which is correct. T-011 should either seed version 1 in the first migration or fail at start-up with a clear message.
6. **T-012 and T-033: ESCALATED is not a core `Verdict`.** It is a deep-review outcome, so the decision store and API need their own type covering it.
7. **T-012: validate `policyProfile` against the known profiles before building a `ScreeningRequest`.** It is client-supplied and `toString` prints it, so an unknown value should be rejected at the API rather than reach a log line.
