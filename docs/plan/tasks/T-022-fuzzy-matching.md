---
id: T-022
title: Bounded fuzzy matching for severe terms
phase: 1
status: done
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

- [x] Substitution, insertion, deletion and transposition of a synthetic severe term are found at tolerance 1; tolerance 2 cases only when the entry allows it.
- [x] A benign token within distance 1 of a severe term is not flagged when it is in the vocabulary; an allow-phrase suppresses the fuzzy hit inside it.
- [x] `e2e/tests/api/screen.spec.ts`: one substitution inside `zzslurlongterm` is BLOCK with `LEXICON_SEVERE` through `/v1/screen`; the exact seeded HIGH term with two edits is not blocked (tolerance 0).
- [x] Cost stays inside the latency budget with 2,000 fuzzy-enabled synthetic entries; numbers in the PR.
- [x] Every `SKELETON` marker naming T-022 is removed; `./scripts/verify.sh` passes.

## Plan

**Structure: a trie of fuzzy spellings walked with Damerau (OSA) rows.** A new package-private `FuzzyIndex` in `match` (the name keeps it inside `RESTRICTED_NAMES_ARE_DETERMINISTIC`) holds the spellings of ACTIVE entries with tolerance above 0, as code-point tries in flat arrays. Matching one word walks the trie depth first, computing one DP row per node (substitution, insertion, deletion and adjacent transposition each cost 1), and prunes a subtree once the row minimum exceeds the largest tolerance under it. Shared prefixes are computed once, and pruning keeps the visit near the word's neighbourhood, so the cost grows with the word and the tolerance, not with the lexicon. A Levenshtein automaton gives the same answers at more build cost and code; a DP per entry costs 2,000 × words × candidates. The timing test decides; numbers go in the PR.

**Where a spelling may match** (same rules as exact matching, section 5.2), within one word of a candidate at a time:

| Mode | Normal candidate | Flat candidate |
| --- | --- | --- |
| WHOLE_WORD | the whole word | the whole candidate (it is one word) |
| PREFIX | a prefix of the word | the whole candidate |
| STEM | any substring of the word | the whole candidate |
| ANYWHERE | any substring of the word | any substring |

So two tries: *anchored* (every fuzzy spelling; the DP starts at the word start and reads the last column for a whole word or the best column for a prefix) and *floating* (STEM and ANYWHERE spellings; the DP may start at any column, and tracks where the best alignment started). A spelling containing a non-word code point (several words) is left out of fuzzy matching: a word never contains a space. Known gap, documented.

**Hits.** Distance 0 is the exact matcher's; fuzzy reports only 1 to the entry's tolerance, the smallest distance per word and entry. Fuzzy hits join the exact hits of the same entry in `LexiconMatcher.match`, so the existing merge, "one occurrence, one signal", and allow-phrase cancellation (`coveredByPhrase`, spans already computed) apply unchanged. An occurrence with any exact hit is `LEXICON` with the best exact score; one found only fuzzily is `LEXICON_FUZZY`, scores `FUZZY_SCORE` = 0.75, and carries the smallest distance.

**Why 0.75:** below `DERIVED_SCORE` (0.9) as the order requires, and between the built-in HIGH review (0.5) and block (0.8) thresholds, so a fuzzy HIGH hit goes to REVIEW while a fuzzy SEVERE hit blocks by rule 2. A placeholder for H-005, like 0.9.

**Benign vocabulary guard** (superseded by item 5 below). A fuzzy hit is dropped when the word holding it, in the candidate where it was found, is listed in the vocabulary (`VocabularyIndex.kinds(candidate, start, end)` non-empty; public API only). Exact hits are unaffected (the lexicon wins, section 5.3). `LexiconMatcher.build` takes the `VocabularyIndex`; `SnapshotBuilder` builds the index first. `match` then depends on `vocab`; `vocab` does not depend on `match`, so no cycle.

**Evidence.** `EvidenceRef` gains an `OptionalInt distance` component (the record exception of the coding standard) with the existing constructors keeping it empty. `decision_signal.evidence` is jsonb built with `jsonb_strip_nulls`, so the app writes and reads a `distance` key with no migration; existing rows are unchanged.

**Length limits.** The loader constants stay the only copy; `FuzzyIndex` trusts loaded entries and a test pins that an entry the loader would refuse is refused there, not here. Tolerance 2 is read per entry, so tolerance-2 edits match only where allowed.

**Tests (first).**
- `FuzzyIndexTest`: substitution, insertion, deletion, transposition at tolerance 1; two edits only at tolerance 2; distance 0 not reported; mode table above, including the flat candidate; multi-word spelling skipped; a property test that the trie distance equals a plain OSA reference over many synthetic word pairs.
- `LexiconMatcherTest`: source, score, distance in the signal; exact beats fuzzy in one occurrence; allow-phrase and vocabulary suppression; a vocabulary word does not suppress an exact hit; LOW entries never fuzzy (the loader refuses; nothing to index).
- `EvidenceRefTest`, `DecisionRowsTest`/repository mapping for the distance.
- `LexiconMatcherTimingTest`: add 2,000 fuzzy entries (tolerance 1 and 2, all modes) and report the match time for a 100 code point input against the 1,000 µs share.
- e2e `screen.spec.ts`: one substitution inside `zzslurlongterm` is BLOCK with `LEXICON_SEVERE`, stored as `LEXICON_FUZZY` with distance 1; `zzbadword` with two edits is not blocked.

**Docs.** Design 5.2 (fuzzy paragraph, score order, gap), 14 (the structure is not a Levenshtein automaton), 9 (fuzzy score); remove the `SKELETON` marker.

**After the architect's challenge (2026-09-27, CHANGES), folded in:**
1. Entries from the database skip `LexiconLoader`, so the index does not trust them: a spelling below HIGH, or shorter in normalised code points than `LexiconLoader.minimumFuzzyLength(tolerance)` (the constants' only reader besides the loader), is not fuzzy-matched.
2. A spelling of several words with a tolerance is a loader problem (refused row), so it is never silently ignored.
3. In the flat candidate a non-ANYWHERE fuzzy hit must satisfy `Words.noWordsOutside`, as exact hits do.
4. Prefix and floating matching report, per word and spelling, the best alignment of each group of overlapping alignments within tolerance (smallest distance, then leftmost start, then longest span, which covers a substituted last letter); a group holding an exact alignment reports nothing. A second occurrence in one long word (the flat candidate) is kept, so an allow-phrase covering the first cannot hide it.
5. The vocabulary guard: a fuzzy hit is dropped when its original span lies inside a primary word or token the vocabulary lists, when the word holding it in its own candidate is listed, or when its aligned span is itself listed. `kinds()` allocates, so the guard runs only once a fuzzy hit exists. A hit straddling several benign words of the flat candidate stays: that is what the flat candidate is for.
6. Timing: the worst input is one word of 100 code points in every candidate, against ANYWHERE entries at tolerance 2; report p99 as well as the mean.
7. `DecisionRows` refuses a stored distance without a span; the API response never carries evidence.
8. Score stays 0.75 whatever the distance (tolerance 2 already needs 10 code points).

**Risks.** Floating matching inside long agglutinated words raises false positives for SEVERE ANYWHERE entries; the vocabulary guard is the main defence, and the golden-set traps (GS-AF-0012, GS-TR-0010) are checked by running the synthetic harness and by hand against the real data. Allocation: rows are allocated per `match` call, never per node.

## Follow-ups

Proposed tasks (not created; a human decides):

1. **Fixed score for rule-2 blocks.** Report every SEVERE lexicon block at one outward value, so the category score and confidence no longer tell a near miss (0.75) from a derived (0.9) or exact (1.0) spelling. From the security review; recorded as a known limitation in design 5.2. Touches `PolicyProfile` confidence (design section 10) and the API's `CategoryScore`.
2. **Tune `FUZZY_SCORE` and `DERIVED_SCORE` on the golden set** once H-005 lands, with GS-EV-0006 decided (inbox, T-022).
3. **Fuzzy cost on NFKD-expanded input.** Up to about 6.4 ms p99 (about 20 times an ordinary name) with 2,000 anywhere entries at tolerance 2, for the 100 code points with the longest NFKD forms (16 candidates); 2.3 ms with the mixed lexicon. If real lexicons approach that shape, consider bounding the normalised length of the flat candidate in the normaliser (all matchers would benefit), rather than capping fuzzy search, which an evader could pad past.

Test evidence per criterion: `FuzzyIndexTest` (edits, tolerance 2, modes, groups, loader rule, property tests over one, two and three `long`s and a shared many-spelling index), `LexiconMatcherTest.Fuzzy` (signal, score order, merge, allow-phrase, the three vocabulary guards), `LexiconLoaderTest` (one-word rule), `DecisionRowsTest` (distance stored and validated), `LexiconMatcherTimingTest` (budget and linear bound), `e2e/tests/api/screen.spec.ts` (T-022 cases).
