---
id: T-015
title: Policy engine: profiles, ordered rules, two thresholds
phase: 1
status: todo
owner: agent
model: fable
depends_on: [T-003]
human_gate: false
design_refs: [docs/design/09-policy-profiles.md, docs/adr/0002-signals-separate-from-verdicts.md]
---

## Goal

Turn signals into ALLOW, BLOCK or REVIEW exactly as section 10 describes, from versioned configuration.

## Scope

- `PolicyProfile` model and JSON format: per category and severity lower and upper thresholds, the five ordered rules, uncertainty rule parameters.
- Evaluation: strictest verdict wins; reason codes explain the outcome; confidence value defined and documented.
- Three built-in example profiles (default, strict, lenient) as resources, clearly marked as placeholders to tune.
- Profile validation at load: thresholds ordered, no gaps, unknown categories rejected.

## Acceptance criteria

- [ ] Boundary tests: just below, at and just above each threshold; rule order proven with conflicting signals.
- [ ] Uncertainty rule sends low-coverage, low-signal input to REVIEW.
- [ ] Restricted-name hit blocks unless a verified-owner claim covers it.
- [ ] Evaluation is pure and allocation-light; invalid profiles fail to load with precise messages.

## Plan

## Follow-ups
