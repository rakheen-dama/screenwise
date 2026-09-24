---
id: T-014
title: Tokeniser and benign-vocabulary coverage
phase: 1
status: todo
owner: agent
model: opus
depends_on: [T-004, T-010]
human_gate: false
design_refs: [docs/design/04-tier1-pipeline.md]
---

## Goal

Measure how much of the input the system recognises as benign, so the policy layer can tell "clean" from "unknown".

## Scope

- Code-point tokeniser suitable for short names: splits on whitespace and punctuation, keeps apostrophes and hyphens inside words, handles digits and emoji tokens.
- Compact in-memory vocabulary set (consider a minimal perfect hash or sorted arrays; measure before choosing) with per-token kinds (name, place, word).
- Coverage signal: share of tokens recognised, count of unknown tokens, longest unknown token.

## Acceptance criteria

- [ ] Coverage is 1.0 for an all-known input, 0.0 for all-unknown, and correct for mixes; empty input is defined and tested.
- [ ] Memory for 2 million tokens is measured and reported in the PR.
- [ ] Lookup does not allocate per token on the hot path (shown by benchmark or allocation profiling).

## Plan

## Follow-ups
