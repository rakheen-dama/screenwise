---
id: T-040
title: Phase 1 gate review
phase: 1
status: in_progress
owner: agent
model: fable
depends_on: [T-026, T-030, T-031, T-032, T-033, T-034, T-035, T-036, T-037, T-038, T-039, T-041, T-042, T-043, T-044]
human_gate: true
design_refs: [docs/plan/ROADMAP.md, docs/adr/0008-walking-skeleton-first.md]
---

## Goal

Evidence-based sign-off that Phase 1 met its exit criteria, and a list of debt to pay before Phase 2.

## Scope

- Run `/phase-gate 1`. Produce `docs/plan/gates/phase-1-gate.md`.
- Check each Phase 1 exit criterion in `ROADMAP.md` against re-runnable evidence: the golden-set baselines, `perf/thresholds.json` (T-038), the reload, redaction and isolation specs (T-032, T-037, T-036), the shadow-mode runbooks (T-039).
- Check that no `SKELETON` marker anywhere names a done task (T-041's scan), that every hard rule in `CLAUDE.md` has an enforcing test, and that the design docs and module `CLAUDE.md` files still describe the code.
- List the open inbox items and the Phase 2 backlog notes gathered by T-015 and the thickening tasks' follow-ups, so `/plan-phase 2` starts from them.
- Propose tasks for every finding that must be fixed.

## Acceptance criteria

- [ ] Every Phase 1 exit criterion is marked MET or NOT MET with evidence a human can re-run.
- [ ] A human merges the gate PR. Then run `/plan-phase 2`.

## Plan

## Follow-ups
