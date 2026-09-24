---
id: T-010
title: Normalisation pipeline with multiple candidates
phase: 1
status: todo
owner: agent
model: fable
depends_on: [T-002, T-003]
human_gate: false
design_refs: [docs/design/04-tier1-pipeline.md]
---

## Goal

Turn raw input into a small, bounded set of normalised candidates that defeat common evasion, while keeping a map back to the original text.

## Scope

- Steps from section 5.1: NFKC and case folding (`Locale.ROOT`), confusable folding (ICU4J `SpoofChecker` skeleton; add ICU4J via parent POM property), zero-width and control removal, diacritic stripping as an extra candidate, leetspeak and symbol substitution with ambiguous mappings producing multiple candidates, repeated-character collapse, separator removal as an extra candidate, emoji to token.
- `NormalisedText`: the candidate string plus an offset map to original code-point positions.
- Hard cap on candidates (configurable, default 16) with a deterministic priority order; input cap in code points.
- Steps are composable, individually tested, allocation-conscious.

## Acceptance criteria

- [ ] Table-driven tests for each step, including Tshivenda, Sepedi and Afrikaans diacritics, mixed scripts, emoji sequences, surrogate pairs.
- [ ] Properties hold for arbitrary Unicode input: no exception, idempotence of each candidate, candidate count within cap, offset map valid.
- [ ] Ambiguous leet (for example `1`) yields both readings; tests show `zzb4dw0rd`, `z z b a d w o r d` and `zzbaaadword` all produce a candidate equal to `zzbadword`.
- [ ] A micro-benchmark or timing test shows 100 code points normalise in well under 1 ms after warm-up; result recorded in the PR.

## Plan

## Follow-ups
