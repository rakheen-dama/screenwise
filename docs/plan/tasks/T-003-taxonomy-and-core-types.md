---
id: T-003
title: Taxonomy and core value types
phase: 0
status: in_progress
owner: agent
model: opus
depends_on: [T-001]
human_gate: false
design_refs: [docs/design/07-taxonomy.md, docs/design/02-architecture.md, docs/adr/0002-signals-separate-from-verdicts.md]
---

## Goal

The shared vocabulary of the engine as immutable Java types, so every later task speaks the same language.

## Scope

- `taxonomy`: `Category` (the 12 in section 8.1), `TargetGroup` (section 8.2), `Severity` (exists).
- `engine` values: `Signal` (source, category, optional target group, severity, score in [0,1], evidence reference), `SignalSource`, `Verdict` (ALLOW, BLOCK, REVIEW), `ReasonCode`, `Versions` (lexicon, model, policy), `ScreeningRequest` (text, text type, locale hint, profile name), `ScreeningResult`.
- Validation in compact constructors: score range, HATE_SPEECH requires a target group, non-null fields.
- Javadoc stating each contract; `package-info.java` per package.

## Out of scope

- Any matching, policy or normalisation logic. JSON mapping (T-033).

## Acceptance criteria

- [ ] Types are records, enums or sealed interfaces, immutable, with no dependency outside the JDK.
- [ ] Invalid construction is rejected with specific exceptions; boundary tests cover each rule.
- [ ] Enum constants match the design tables exactly; a test pins the names so an accidental rename fails.
- [ ] `./scripts/verify.sh` passes with core coverage gates met.

## Plan

## Follow-ups
