---
id: T-023
title: Restricted-name matcher
phase: 1
status: in_progress
owner: agent
model: opus
depends_on: [T-020]
human_gate: false
design_refs: [docs/design/08-restricted-names.md]
---

## Goal

Deterministic matching of restricted names with rules, qualifiers and exceptions, on every normalised candidate, producing a final, explainable result.

## Scope

**Delivered by the skeleton (T-010, owner-approved widening in ADR 0008):** `RestrictedNameMatcher` with all three rules on whole words (EXACT through `Words.noWordsOutside`, CONTAINS_WORD as a whole-word phrase, CONTAINS_WITH_QUALIFIER), aliases and qualifiers, one match per entry, a SEVERE `RESTRICTED_NAME` signal with score 1.0 and the entry id, on the primary candidate only. `DeepReviewService` refuses to send a restricted-name hit to any provider (T-012).

**Remaining:**

- Exceptions: an exception phrase that covers the hit cancels it (`RestrictedName.exceptions`; `zzbrand fan club` in `data/examples`).
- Every normalised candidate, so an obfuscated name matches; one signal per entry across candidates (the marker in `ScreeningEngineTest`).
- Verified-owner claim seam: `ScreeningRequest` gains an optional set of restricted-name ids the client claims; `PolicyInput` carries it; rule 1 skips a claimed entry while the signal and the skip stay in the evidence. If T-025 has not landed, add the skip to the skeleton rule 1; T-025 keeps it. What a claim is and how a client sends it is a product decision (T-003 follow-up 3, open in the inbox); the API field is T-033's and waits for the answer.

## Out of scope

- Fuzzy or scored matching of names (never), the API field for claims (T-033), restricted-name editing in the console (Phase 2).

## Acceptance criteria

- [ ] The obfuscated synthetic brand (`zzbr4nd supporters`) matches through the digit-folded candidate; `zzbrand fan club` does not, because of the exception phrase.
- [ ] The whole-word rule does not fire inside a longer innocent word (`zzbrandy`).
- [ ] A verified-owner claim skips only the named entry, the skip is visible in the result's evidence, and the signal is still recorded.
- [ ] No randomness, no scores other than 1.0, no fuzzy logic in this path; a test proves fuzzy-enabled lexicon machinery is never consulted for names.
- [ ] `e2e/tests/api/screen.spec.ts`: `zzbr4nd supporters` is BLOCK with `RESTRICTED_NAME` and confidence 1; `zzbrand fan club` carries no `RESTRICTED_NAME` code.
- [ ] Every `SKELETON` marker naming T-023 is removed; `./scripts/verify.sh` passes.

## Plan

T-025 already landed the policy half (`PolicyInput.verifiedOwnerClaims`, `PolicyProfile.verifiedOwners`, `PolicyDecision.claimedRestrictedNames`), so this task is the matcher and the plumbing.

1. `RestrictedNameMatcher.match(List<NormalisedText>)`, the same contract as `LexiconMatcher.match`: primary first. The rule is judged per candidate (a name, its qualifier and EXACT's "no other words" all in one reading). In the flat candidate a name or exception must cover the whole candidate, as the lexicon's non-ANYWHERE modes do. Exceptions are indexed in primary and flat form, bind as whole words, and cancel a hit of their own entry whose original span they cover, found in any candidate. One match per entry: the first uncancelled qualifying hit, primary candidate first.
2. The signal carries the hit's span (`EvidenceRef(id, start, end)`), as the existing test name already promises.
3. `ScreeningRequest` gains `Set<String> verifiedOwnerClaims` (copied, no blanks); the existing constructors keep working with no claims. `EngineSnapshot` runs the matcher on every candidate and passes claims into `PolicyInput`.
4. `ScreeningResult` gains `List<EvidenceRef> claimedRestrictedNames` from the decision (the skip in the result's evidence); the six-argument constructor stays, with no claims. Persisting and exposing the skip waits for the API field (T-033): follow-up.
5. Determinism: an ArchUnit rule that the restricted-name classes never touch the lexicon matcher's types or any random source, and unit tests that a one-edit near miss never matches and repeated runs are equal.
6. Tests first: matcher (obfuscated, exception, `zzbrandy`, per-candidate qualifiers, flat), request/result validation, engine (claim skips only the named entry, signal kept), e2e in `screen.spec.ts`.

Risks: an exception phrase that runs longer than the name only in a derived reading; handled by comparing original spans. More candidates means more automaton passes on the hot path; the list is small and the automaton linear, so the cost is the lexicon's again at most.

## Follow-ups
