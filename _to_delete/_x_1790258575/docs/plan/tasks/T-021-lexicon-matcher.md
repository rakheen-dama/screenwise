---
id: T-021
title: "Lexicon matcher: Aho-Corasick with match modes and allow-phrases"
phase: 1
status: todo
owner: agent
model: fable
depends_on: [T-020]
human_gate: false
design_refs: [docs/design/04-tier1-pipeline.md]
---

## Goal

Find lexicon terms in normalised candidates in one pass, honour each entry's match mode, and cancel hits covered by an allow-phrase.

## Scope

Extends the skeleton matcher from T-010 (WHOLE_WORD, exact only).

- Immutable multi-pattern automaton built once per lexicon version. Decide between a vetted library and a small in-house implementation; justify in the PR (core dependencies need an ADR).
- Match modes: whole word, prefix, stem, anywhere. Word boundaries defined on code points and work for languages that do not tokenise like English.
- Allow-phrases cancel overlapping hits for their entry only.
- Output: `Signal`s with evidence that refers to entry id and original-text span, deduplicated across candidates.

## Acceptance criteria

- [ ] Each match mode has positive and negative tests, including the innocent-substring trap (a synthetic `zzbadwordville` style case must not hit a whole-word entry).
- [ ] Allow-phrase tests: cancels inside the phrase, does not cancel a second occurrence outside it.
- [ ] Same hit found through several candidates yields one signal.
- [ ] Building 50,000 entries and matching 100 code points meet the budget in `docs/design/14-stack-deployment.md`; numbers in the PR.
- [ ] Thread-safety test: many threads match against one automaton.

## Plan

## Follow-ups
