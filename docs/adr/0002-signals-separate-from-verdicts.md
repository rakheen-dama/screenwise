# 0002. Signals are separate from verdicts; policy profiles are versioned configuration

- Status: accepted
- Date: 2026-09-19
- Deciders: Rakheen (owner), Claude (design)

## Context

Different clients need different strictness, and the 90% single-call target has to be tuned against measured error rates without code changes.

## Options considered

1. **Engine returns verdicts.** Simple; every threshold change is a release, and one client's needs leak into another's.
2. **Engine returns signals; a policy profile maps them to ALLOW, BLOCK or REVIEW.** More types; tuning becomes data.

## Decision

Engine components emit `Signal`s: source, category, target group, severity, calibrated score, evidence. A versioned `PolicyProfile` applies ordered rules and two thresholds per category to produce the verdict. Every decision stores lexicon, model and policy versions.

## Consequences

Thresholds can be replayed against past traffic before activation. Scores must be calibrated for thresholds to mean anything. Policy evaluation needs exhaustive boundary tests.

## How we would know this was wrong

Profiles grow special cases that are really engine logic, or clients cannot predict verdicts from the documented rules.
