---
id: T-021
title: "Lexicon matcher: match modes, allow-phrases and evidence spans"
phase: 1
status: in_progress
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

- [ ] Each match mode has positive and negative tests: the innocent-substring trap (`zzbadwordville` must not hit a WHOLE_WORD entry), a STEM entry found inside a synthetic agglutinated form, ANYWHERE inside a longer word, PREFIX only at a word start.
- [ ] Allow-phrase tests: cancels inside the phrase, does not cancel a second occurrence outside it, cancels only its own entry.
- [ ] The same hit found through several candidates yields one signal; two occurrences yield two spans in evidence and one signal per span.
- [ ] `e2e/tests/api/screen.spec.ts`: the seeded ANYWHERE SEVERE term (`LEX-zz-0002`) inside a longer word is BLOCK with `LEXICON_SEVERE`; `zzbadword lime` (the seeded allow-phrase) is not BLOCK.
- [ ] Building 50,000 synthetic entries and matching 100 code points meet the budget; numbers in the PR.
- [ ] Thread-safety test: many threads match against one automaton while another swaps snapshots.
- [ ] Every `SKELETON` marker naming T-021 is removed; `./scripts/verify.sh` passes.

## Plan

## Follow-ups
