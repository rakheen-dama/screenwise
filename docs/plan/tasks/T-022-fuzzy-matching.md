---
id: T-022
title: Bounded fuzzy matching for severe terms
phase: 1
status: in_progress
owner: agent
model: fable
depends_on: [T-021]
human_gate: false
design_refs: [docs/design/04-tier1-pipeline.md, docs/design/07-taxonomy.md]
---

## Goal

Catch near-miss spellings of the worst terms without drowning innocent words in false positives.

## Scope

**Delivered by the skeleton:** `SignalSource.LEXICON_FUZZY` exists and the policy already blocks a SEVERE fuzzy hit (T-010); `LexiconLoader` refuses tolerance on short terms at load (tolerance 1 needs 6 code points, 2 needs 10, HIGH or SEVERE only; T-004); `lexicon_entry.fuzzy_tolerance` is stored and loaded (T-011); the console writes 0 (T-013). The seeded `LEX-zz-0002` (`zzslurlongterm`, SEVERE, tolerance 1) is the e2e fixture.

**Remaining:**

- Edit-distance matching (1 or 2 per entry) only for entries that opt in, over words of each candidate. Choose the simplest structure that meets the budget with 2,000 fuzzy-enabled entries (a bounded DP over candidate words, or a Levenshtein automaton); justify in the PR.
- The length limits come from the `LexiconLoader` constants, not a second copy (from T-004 follow-up 2).
- Fuzzy hits carry a lower score than exact hits, source `LEXICON_FUZZY`, and the distance in evidence.
- Fuzzy hits score below `LexiconMatcher.DERIVED_SCORE` (0.9, T-021), so the order is exact, then derived exact, then fuzzy. Design 5.2 and section 10 say so.
- Allow-phrases and an exact benign-vocabulary token on the same span suppress a fuzzy hit. `LexiconMatcher.match` already finds every allow-phrase occurrence by original span, in any candidate and bound by the entry's mode (T-021). Reuse those spans rather than scanning again. Use `VocabularyIndex`'s public API only: T-024 may change its internals in parallel.

## Out of scope

- Fuzzy matching of restricted names (never; ADR-level rule) and of LOW or MEDIUM entries. The rule `RESTRICTED_NAMES_ARE_DETERMINISTIC` (T-023) keeps the name path off any type named `Lexicon*`, `MatchMode` or `*Fuzzy*`: put fuzzy code in such a type, never in the shared `AhoCorasick`, `Patterns` or `Words`, or the rule stops proving anything.

## Acceptance criteria

- [ ] Substitution, insertion, deletion and transposition of a synthetic severe term are found at tolerance 1; tolerance 2 cases only when the entry allows it.
- [ ] A benign token within distance 1 of a severe term is not flagged when it is in the vocabulary; an allow-phrase suppresses the fuzzy hit inside it.
- [ ] `e2e/tests/api/screen.spec.ts`: one substitution inside `zzslurlongterm` is BLOCK with `LEXICON_SEVERE` through `/v1/screen`; the exact seeded HIGH term with two edits is not blocked (tolerance 0).
- [ ] Cost stays inside the latency budget with 2,000 fuzzy-enabled synthetic entries; numbers in the PR.
- [ ] Every `SKELETON` marker naming T-022 is removed; `./scripts/verify.sh` passes.

## Plan

## Follow-ups
