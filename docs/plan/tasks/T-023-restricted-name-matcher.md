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

T-010's skeleton already implements the three rules (exact, contains as whole words, contains with qualifier) on the primary candidate, and emits a SEVERE `RESTRICTED_NAME` signal with the entry id. This task completes it.

- Exceptions list per entry: an exception phrase that covers the hit cancels it.
- Runs on all normalised candidates, so obfuscated names match (the skeleton reads the primary candidate only).
- Verified-owner claim support: a caller-supplied set of entry ids to skip, recorded in evidence. The claim reaches the policy through `PolicyInput`; rule 1 skips it there, keeping the evidence.

## Acceptance criteria

- [ ] Obfuscated synthetic brand (`zzbr4nd official`) matches; an exception phrase does not.
- [ ] Whole-word rule does not fire inside a longer innocent word.
- [ ] Verified-owner skip works only for the named entry and is visible in the result.
- [ ] No randomness, no scores other than 1.0, no fuzzy logic in this path.

## Plan

## Follow-ups
