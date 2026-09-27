---
id: T-024
title: Tokeniser and benign-vocabulary coverage
phase: 1
status: in_progress
owner: agent
model: opus
depends_on: [T-020]
human_gate: false
design_refs: [docs/design/04-tier1-pipeline.md]
---

## Goal

Measure how much of the input the system recognises as benign, so the policy layer can tell "clean" from "unknown".

## Scope

**Delivered by the skeleton (T-010):** `Words` (a word is a maximal run of letters, digits and marks; `forEach`, `isWholeWord`, `noWordsOutside`), `VocabularyIndex` as a hash set of tokens indexed through the primary candidate, and `Coverage(words, known)` whose `ratio()` is 0 for text with no words, so empty or symbol-only input is uncertain. Keep that rule.

**Remaining:**

- Tokeniser rules for short names: apostrophes and hyphens inside words, digits, emoji tokens (T-020 reduces an emoji sequence to its base code points; making each one a token is this task's). `Words` is shared with both matchers' whole-word test, so a change here changes lexicon boundaries: run the matcher tests, and own `Words` (T-021 and T-023 do not edit it).
- Compact in-memory structure with per-token kinds (name, place, word from `BenignVocabulary.kind`). Measure before choosing (hash set of strings, sorted hashes, minimal perfect hash) for 2 million tokens.
- `Coverage` gains the unknown-token count and the length of the longest unknown token (its length, never its text: it is screened content).
- Lookup without allocation per token (today a `substring` per word).
- Cross-dataset check (from T-004 follow-up 1): tokens that are also lexicon terms are reported at build time by token line and entry id only, as a `DataSetValidator` rule so the importer's dry run (T-031) shows it too.

## Out of scope

- Weighting by token kind or language (Phase 3), the locale hint (T-026).

## Acceptance criteria

- [x] Coverage is 1.0 for an all-known input, 0.0 for all-unknown and for no words, and correct for mixes; apostrophe, hyphen, digit and emoji tokens are tested; unknown count and longest-unknown length are tested.
- [x] Matcher tests (T-010, T-021, T-023 where merged) still pass with the new boundaries. (The matchers' boundaries did not change: coverage got its own tokens. `WordsTest.apostrophesHyphensAndEmojiStayMatcherBoundaries` pins that, and the matcher suites are untouched and green.)
- [x] Memory for 2 million synthetic tokens is measured and reported in the PR.
- [x] Lookup does not allocate per token on the hot path, shown by an allocation-counting test or profiling output in the PR.
- [x] The cross-dataset rule reports a synthetic token that is also a lexicon term, naming line and entry id only.
- [x] Every `SKELETON` marker naming T-024 is removed; `./scripts/verify.sh` and `./scripts/e2e.sh` pass (coverage changes can move existing e2e cases between ALLOW and REVIEW).

## Plan

**Two segmentations, one owner.** `Words` keeps its matcher boundaries exactly as they are (a word is a run of letters, digits and marks). Joining words across `'` or `-`, or making emoji word code points, would let `zzbadword's`, `zzbadword-club` and `zzbadword🔥` escape WHOLE_WORD and EXACT entries, so the matchers keep today's boundaries and a test pins that. Coverage reads **tokens**, a new `Words.forEachToken`:

- a run of word code points, where a single apostrophe (`'`, `’`) or hyphen (`-`, `‐`) between two word code points joins (`o'brien`, `riverbank-runners`, `st mary's`); a doubled joiner or one at an edge does not;
- each emoji (`Character.isExtendedPictographic`) is a token of its own, and two regional indicators are one token (a flag); a listed emoji counts as known, an unlisted one is not counted (changed in review: counting it unknown sent `★ Soweto Stokvel ★` to REVIEW with no emoji list in sight);
- digits are word code points, so `2024` and `covid19` are tokens. A number is looked up like any word and is unknown unless listed: `88` and `1488` are hate codes, so numbers must not count as benign by default (design 5.1 already says an all-digit word lowers coverage). Stop words likewise are vocabulary `WORD` tokens, not a built-in list.

**Known.** A token is known when the index holds it whole (joiners compared as `'` and `-` whatever their form), or when it has joiners and every part is known, skipping a one-letter part next to an apostrophe (`'s`, `'n`, `o'`, `d'`) provided another part counts. So `sipho's` is known through `sipho`, and `riverbank-runners` through its two parts.

**`Coverage(words, known, unknown longest)`**: `words` counts tokens; `unknown()` is `words - known`; `longestUnknown` is the code-point length of the longest unknown token, never its text. `ratio()` is unchanged (0 for no tokens).

**`VocabularyIndex`** becomes an open-addressing hash table over packed UTF-8: one `byte[]` holding `[length][kinds bitmask][UTF-8 bytes]` per distinct token, and an `int[]` of slots (offset + 1; 0 is empty) sized for load 0.6 with multiply-shift range reduction, linear probing. Lookup hashes the token's code points in place and compares by encoding code points on the fly: no `substring`, no allocation per token. Tokens over 255 UTF-8 bytes are dropped at build (no screened word is that long). `kinds(text, start, end)` returns the token's `VocabularyKind`s. Measured against `HashSet<String>` and sorted 64-bit hashes (probabilistic: a colliding unknown token would count as benign) for 2 million synthetic tokens in `VocabularyIndexScaleTest`, which reports memory and lookup time through `TestReporter`.

**Allocation.** `VocabularyIndexAllocationTest` uses `com.sun.management.ThreadMXBean.getThreadAllocatedBytes`: after warm-up, the bytes allocated per `coverage` call do not grow with the number of tokens (a 1-token and a 40-token input allocate the same).

**Cross-dataset rule.** `DataSetValidator` remembers each vocabulary token's file and line and each non-retired lexicon entry's term and variants; `findings()` reports a token equal to a term or variant as a `DataProblem` (vocabulary file, token line, lexicon entry id, a fixed message). Findings are not problems: the README says the lexicon wins when both apply, so `verify` and the importer do not fail on them. Printing them in the importer's dry run is T-031 follow-up 2 (now unblocked); not done here, to keep the app out of this task.

**Tests first:** `WordsTest` (token rules, matcher boundaries unchanged), `VocabularyIndexTest` (joined tokens, parts, clitics, emoji, flags, digits, kinds, coverage counts), `CoverageTest`, `DataSetValidatorTest` (finding by line and id; retired entries ignored; no term text in the message), the scale and allocation tests. Then run all matcher tests, the synthetic golden set and e2e.

**Risks.** Coverage denominators change (`riverbank-runners` was two words, now one token; emoji now count), which can move golden-set or e2e cases between ALLOW and REVIEW. Build time for 2 million tokens goes through the full normaliser; measured, and left alone if it stays off the hot path within seconds.

**Review changes.** The code review asked for an e2e spec (added to `screen.spec.ts`: joined token, clitic, decoration, unknown part, emoji alone), for the findings to be visible (`DataDirectoryValidationTest` publishes them), for a loader rule rejecting curated lines that are not one token, and for emoji not to penalise decorated names. Also taken: en dash as a joiner, NFC in the findings comparison, an absolute allocation bound.

**Results.** 2 million synthetic tokens (8.1 letters on average): the index holds 32 MB, a `HashSet<String>` 180 MB, sorted 64-bit hashes 17 MB (rejected: probabilistic). Covering a 100 code point name takes about 0.9 µs; the build takes about 2.4 s. A `coverage` call allocates 56 bytes for one token and for forty (with a `substring` per token the test measured 104 and 1,976 and failed). The 96 curated golden items get the same verdicts as on `main` (scratch run, not committed). The real `data/` has 36 cross-dataset findings, none between a curated vocabulary token and a curated lexicon term: 35 are candidate-file tokens, and one is a curated staples token equal to candidate PB-af-0134.

## Follow-ups

Proposed, none started:

1. **T-031 follow-up 2 is unblocked.** Print `DataSetValidator.findings()` in the importer's report (count, then file, line and id). Not done here to keep the app out of this task.
2. **Stop words and benign emoji in the vocabulary.** Stop words get no built-in rule and are unknown until listed; unlisted emoji are left out of coverage, and listing one makes it count as known. `staples-groups.txt` (human-owned) or T-044's word lists should carry `and`, `the`, `of`, `van`, `se`, `na` and so on, and a short list of benign emoji. This is the lever T-045's note pointed at.
3. **A primary-only path for building indexes.** `VocabularyIndex.build` (like the matchers) normalises each token into every candidate and keeps the first. A `Normaliser.primary(String)` would cut the 2.4 s build for 2 million tokens. Only worth it if reload time matters (T-043).
4. **Findings for H-002 and H-004 reviewers.** Curated `staples-groups.txt` line 147 equals the spelling of candidate entry PB-af-0134. Decide which side is right before the candidate is promoted.
