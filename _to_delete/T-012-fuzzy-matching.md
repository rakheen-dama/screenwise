---
id: T-012
title: Bounded fuzzy matching for severe terms
phase: 1
status: todo
owner: agent
model: fable
depends_on: [T-011]
human_gate: false
design_refs: [docs/design/04-tier1-pipeline.md, docs/design/07-taxonomy.md]
---

## Goal

Catch near-miss spellings of the worst terms without drowning innocent words in false positives.

## Scope

- Edit-distance matching (1 or 2, per entry `fuzzy_tolerance`) only for entries that opt in; refuse tolerance on terms shorter than a configured length at load time.
- Fuzzy hits carry lower scores than exact hits and are marked in evidence.
- Allow-phrases and benign-vocabulary exact matches suppress fuzzy hits on the same span.

## Acceptance criteria

- [ ] Substitution, insertion, deletion and transposition cases for a synthetic severe term are found at tolerance 1; tolerance 2 cases only when configured.
- [ ] A benign token within distance 1 of a severe term is not flagged when it is in the vocabulary (tested with synthetic tokens).
- [ ] Cost stays inside the latency budget with 2,000 fuzzy-enabled entries; numbers in the PR.

## Plan

## Follow-ups
