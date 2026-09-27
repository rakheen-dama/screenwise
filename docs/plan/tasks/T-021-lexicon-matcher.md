---
id: T-021
title: "Lexicon matcher: match modes, allow-phrases and evidence spans"
phase: 1
status: done
owner: agent
model: fable
depends_on: [T-020]
human_gate: false
design_refs: [docs/design/04-tier1-pipeline.md]
---

## Goal

Find lexicon terms in every normalised candidate in one pass, honour each entry's match mode, and cancel hits covered by an allow-phrase.

## Scope

**Delivered by the skeleton (T-010):** an in-house code-point Aho-Corasick automaton (`match.AhoCorasick`, sorted transitions, no boxing) built once per snapshot from ACTIVE entries, their terms and variants; `LexiconMatcher` matching every entry as WHOLE_WORD; `LexiconMatch` with spans in original code points and `toSignal()` (source LEXICON, score 1.0, evidence = entry id); innocent-word trap tests. The automaton is the decision (T-010 architect review, point 7): no library, no ADR, do not revisit. Allow-phrases already reach the matcher: `LexiconEntry.allowPhrases` (T-004) is loaded from `lexicon_exception` (T-011).

**Remaining:**

- Match modes `PREFIX`, `STEM` and `ANYWHERE` by the entry's `matchMode`; word boundaries on code points through `Words.isWholeWord`, which T-024 owns. Do not edit `Words` here; if a boundary rule is missing, propose it to T-024.
- Allow-phrases cancel the hits they cover for their entry only; phrases go through the same normaliser as terms.
- Spans join the evidence (`EvidenceRef`; the marker on `LexiconMatch.toSignal()`, T-010 architect review point 6) and never leave the app.
- The same entry found through several candidates or spellings yields one signal per original span; define the score of a hit found only in a derived candidate (keep 1.0 or lower it) and say so in `04-tier1-pipeline.md`.
- Build and match cost against the budget in `docs/design/14-stack-deployment.md` (1 to 2 ms for matching).

## Out of scope

- Fuzzy matching (T-022), aggregation across sources (T-026), any effect of the locale hint (T-026).

## Acceptance criteria

- [x] Each match mode has positive and negative tests: the innocent-substring trap (`zzbadwordville` must not hit a WHOLE_WORD entry), a STEM entry found inside a synthetic agglutinated form, ANYWHERE inside a longer word, PREFIX only at a word start.
- [x] Allow-phrase tests: cancels inside the phrase, does not cancel a second occurrence outside it, cancels only its own entry.
- [x] The same hit found through several candidates yields one signal; two occurrences yield two spans in evidence and one signal per span.
- [x] `e2e/tests/api/screen.spec.ts`: the seeded ANYWHERE SEVERE term (`LEX-zz-0002`) inside a longer word is BLOCK with `LEXICON_SEVERE`; `zzbadword lime` (the seeded allow-phrase) is not BLOCK.
- [x] Building 50,000 synthetic entries and matching 100 code points meet the budget; numbers in the PR.
- [x] Thread-safety test: many threads match against one automaton while another swaps snapshots.
- [x] Every `SKELETON` marker naming T-021 is removed; `./scripts/verify.sh` passes.

## Plan

**Shape.** `LexiconMatcher.match(List<NormalisedText> candidates)` (primary first) replaces the per-candidate call: matching, allow-phrase cancellation and de-duplication need every candidate at once, and `EngineSnapshot` calls it once. Allow-phrases become patterns in the same automaton, tagged with their entry, so one pass per candidate finds terms, variants and phrases.

**Modes**, tested on the candidate through `Words.isWholeWord` (T-024 owns `Words`):

| Mode | Hit counts when |
| --- | --- |
| `WHOLE_WORD` | `isWholeWord(start, end)` |
| `PREFIX` | the hit starts a word: `isWholeWord(start, length)`, whose right-hand test is vacuous at the end of the text |
| `STEM` | anywhere inside the candidate's words |
| `ANYWHERE` | anywhere |

A term's code points are all word code points, so on any one candidate STEM and ANYWHERE find the same hits. They differ in the **flat candidate**: every separator is gone and the whole input reads as one word, so a root could match across two innocent words of any multi-word name. The flat candidate exists for "a term spaced out as the whole input" (section 5.1). So in a flat candidate a non-ANYWHERE hit counts only when it covers every word code point (`Words.noWordsOutside`); ANYWHERE hits count anywhere, which is what "even across word boundaries" means. The joined candidate only joins punctuation inside words and runs of short words, which are deliberate evasions, so every mode applies there as usual. To know a candidate is flat, `Step` gains `FLAT` (set with `SEPARATORS` by `Separators.flat`, never alone). The change is additive and the candidate texts do not change. The joined candidate comes before the flat one, so when the two are identical (`z z b a d w o r d`) the de-duplicated candidate keeps the joined, non-FLAT identity. A normaliser test pins this.

**Allow-phrases.** Each phrase is indexed twice: its primary form, and its flat form (non-word code points removed), so that `zzbadword-lime` is covered through the joined candidate just as `zzbadword lime` is. It binds with its entry's mode, including the flat rule: `zzbadword lime` does not cover `zzbadword limerick` for a WHOLE_WORD entry, and a STEM entry's phrase covers inflected forms. A phrase occurrence found in any candidate cancels the hits of **its own entry** whose original span lies inside the phrase's original span, in every candidate. The leet reading of `zzb4dword lime` is therefore still covered, and a second, separate occurrence stays a hit.

**One signal per occurrence.** Hits are kept in original code points. Hits of the same entry whose original spans overlap (sorted by start, merged while `start < currentEnd`, so touching spans stay apart) are one occurrence, whether through several candidates, the term and a variant, or overlapping matches. It is reported once, with the span covering them all and the best score. Two separate occurrences give two matches and two signals. Output order is deterministic (span start, then entry id).

**Score.** `LexiconMatcher.DERIVED_SCORE`. 1.0 when some hit of the occurrence is in the primary candidate. 0.9 when it was found only in derived candidates: a derived candidate is a reading of the text, not the text, and derived readings produce accidental hits (`3rd` reads `erd`, diacritic stripping merges words the marks keep apart). 0.9 is above every block threshold of the built-in profiles (0.8), so no verdict changes today. A profile can still send obfuscated-only hits to REVIEW by blocking above 0.9. SEVERE blocks by rule 2 whatever the score. It is a placeholder, tuned on the golden set (H-005), and documented in `04-tier1-pipeline.md` section 5.2. It changes the API's `confidence` for obfuscated-only blocks (1.0 to 0.9), and the PR names that. T-022's fuzzy score must sit below it (exact > derived exact > fuzzy).

**Contract.** `match` throws if the list is empty or its first candidate is not primary. The matcher stays immutable, and all per-request state is local. The sort uses a static comparator, the merge uses no streams, and `noWordsOutside` is O(n) per flat hit, which is fine because hits are rare.

**Evidence.** `EvidenceRef` gains `Optional<Span> span` (`Span(start, end)` in original code points, `0 <= start < end`), with the one-argument constructor kept (coding standard's record exception). `LexiconMatch(entry, start, end, score).toSignal()` fills it. The app stores it in `decision_signal.evidence` jsonb as `start`/`end` beside `ref` through `jsonb_strip_nulls(jsonb_build_object(...))` (no migration; absent spans store no key; old rows read back without a span). The API never shows evidence. Restricted-name spans are T-023's.

**Tests** (synthetic tokens only):
- `LexiconMatcherTest`: every mode positive and negative (the `zzbadwordville` trap for WHOLE_WORD; STEM inside `ukuzzrootwa`; ANYWHERE inside a longer word; PREFIX at a word start and not mid-word); the flat rule (STEM root across two words is no hit, spaced out as the whole input is a hit; ANYWHERE across words is a hit); allow-phrases (cancels inside, second occurrence outside stays, only its own entry, leet reading still covered, `limerick` not covered); dedupe (several candidates give one match, term plus overlapping variant give one, two occurrences give two); score 1.0 in primary and 0.9 derived-only.
- `LexiconMatchTest` / `EvidenceRefTest`: span in the evidence, validation, `toString` shows no text.
- Thread safety: threads match through `ScreeningEngine` while another swaps two snapshots with different lexicons; each result agrees with its snapshot's versions.
- Timing (`LexiconMatcherTimingTest`, pattern of `NormalisationTimingTest`): build 50,000 synthetic entries, then match a 100 code point input's candidates. Averages go through `TestReporter` and are asserted under 2 ms for matching; the build is reported (and bounded loosely).
- App: `DecisionRowsTest` round-trips the span. e2e `screen.spec.ts`: `LEX-zz-0002` inside a longer word is BLOCK with `LEXICON_SEVERE`; `zzbadword lime` is not BLOCK; the stored `decision_signal.evidence` of a lexicon hit carries `start`/`end`.

**Docs.** `04-tier1-pipeline.md` 5.2: the mode table, the flat rule, phrase semantics and the derived score. `screenwise-core/CLAUDE.md`: one line on modes and the flat rule. `data/lexicon/README.md`: phrase binding.

**Risks.** The flat-candidate rule may miss a STEM root spaced across words inside a longer name. That is the price of not blocking innocent names, and the golden set will show whether it matters. PREFIX's loop is O(word length) per hit, and hits are rare. The allow-phrase semantics are a product call; they are documented in section 5.2 and in `data/lexicon/README.md`.

## Follow-ups

Where each went (2026-09-27): the first two became T-047; the deep-review item is a Phase 2 planning input in `ROADMAP.md`; the T-022 and T-026 notes are in those task files.

- **Diacritic-insensitive terms (proposed task, from the code review).** Terms, variants and phrases are indexed in their primary form only, which keeps marks. Input marks are stripped only in a derived candidate, so a term curated with a mark never matches the same word typed without it. This predates T-021 (T-010). Index each spelling's diacritic-stripped reading too (as `Patterns.flat` does for phrases), or have validation require the stripped variant. This matters for Tshivenda, Sepedi and Afrikaans entries.
- **Partly joined multi-word phrases, and multi-word terms run together (5.2 states the gap).** A phrase of three or more words joined in only some places inside a longer name is not recognised. An ANYWHERE term written with a space does not get a run-together form. Both could index the spelling's separator readings through the normaliser.
- **Deep review must not send entry ids (security review).** `DeepReviewRequest` carries the whole `StoredDecision`, now spans included. When a real provider replaces the fake one, send category, severity and span, not lexicon ids, or record in section 6 that the disclosure is accepted. Belongs to the task that adds the real provider.
- **For T-022:** fuzzy hits must score below `DERIVED_SCORE` (exact, then derived exact, then fuzzy). The phrase spans computed in `LexiconMatcher.match` are the place to suppress fuzzy hits inside allow-phrases.
- **For T-026 and H-005:** tune `DERIVED_SCORE` on the golden set. A scratch run of the curated set gave 8 mismatches on the branch against 17 on main, with no new ones. The remaining 8 are REVIEW-versus-BLOCK tuning plus two unexpected categories, by id: GS-AF-0007, GS-AF-0011, GS-EN-0014, GS-EN-0015, GS-ZU-0010, GS-ZU-0011, GS-ZU-0013, GS-ZU-0014.
