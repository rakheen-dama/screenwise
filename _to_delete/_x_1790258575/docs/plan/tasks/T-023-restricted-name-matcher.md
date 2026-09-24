---
id: T-023
title: Restricted-name matcher
phase: 1
status: todo
owner: agent
model: opus
depends_on: [T-020]
human_gate: false
design_refs: [docs/design/08-restricted-names.md]
---

## Goal

Deterministic matching of restricted names with rules, qualifiers and exceptions, producing a final, explainable result.

## Scope

Extends the skeleton EXACT-only matcher from T-010.

- Rules: exact, contains (whole word), contains with qualifier. Exceptions list per entry.
- Runs on all normalised candidates. Emits a `RESTRICTED_NAME` signal with reason code and entry id.
- Verified-owner claim support: a caller-supplied set of entry ids to skip, recorded in evidence.

## Acceptance criteria

- [ ] Obfuscated synthetic brand (`zzbr4nd official`) matches; an exception phrase does not.
- [ ] Whole-word rule does not fire inside a longer innocent word.
- [ ] Verified-owner skip works only for the named entry and is visible in the result.
- [ ] No randomness, no scores other than 1.0, no fuzzy logic in this path.

## Plan

## Follow-ups
