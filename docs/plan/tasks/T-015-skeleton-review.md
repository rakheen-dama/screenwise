---
id: T-015
title: "Skeleton 6 of 6: skeleton review and thickening plan"
phase: 1
status: in_progress
owner: agent
model: fable
depends_on: [T-013, T-014]
human_gate: true
design_refs: [docs/adr/0008-walking-skeleton-first.md, docs/plan/ROADMAP.md]
---

## Goal

Confirm the skeleton stands, record what it taught us, and re-check the thickening backlog (T-020 to T-040) against the code that now exists before anyone starts on it.

## Scope

- Audit: every `SKELETON` comment maps to a todo task; the architecture rules in `CLAUDE.md` each have at least one enforcing test; the e2e suite covers the skeleton flow end to end; the recorded p99 is within an order of magnitude of budget.
- Revise T-020 to T-040: dependencies, scope that the skeleton already delivered, acceptance criteria that now need an e2e spec. Propose new tasks for gaps. Run `python3 scripts/tasks.py validate`.
- Write `docs/plan/gates/skeleton-gate.md` with findings and a recommendation.

## Acceptance criteria

- [ ] Gate report merged by a human.
- [ ] `python3 scripts/tasks.py status` shows the thickening tasks ready in a sensible order.

## Plan

## Follow-ups
