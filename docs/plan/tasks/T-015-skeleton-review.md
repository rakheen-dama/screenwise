---
id: T-015
title: "Skeleton 6 of 6: skeleton review and thickening plan"
phase: 1
status: done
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

- [ ] Gate report merged by a human. (Met by the owner merging this PR; the report is `docs/plan/gates/skeleton-gate.md`.)
- [x] `python3 scripts/tasks.py status` shows the thickening tasks ready in a sensible order. With T-015 done, the ready set is T-020, T-025, T-030, T-031, T-032, T-036, T-037, T-041 and T-042, which is wave 1 of the report. `validate` passes (39 tasks).

## Plan

No production code; the output is a gate report and a revised backlog.

1. **Audit** (read-only subagent):
   - every `SKELETON` marker is in the agreed form and maps to a todo task whose scope covers it;
   - each architecture and hard rule in `CLAUDE.md` names its enforcing test or check, or is flagged as unenforced;
   - e2e coverage of the skeleton flow, with any `fixme` left;
   - recorded p99 against the budget;
   - leftovers: TODOs, done tasks with unticked criteria;
   - the T-010 to T-014 follow-ups mapped to their target tasks.
2. **Backlog revision** (architect subagent), editing T-020 to T-040 only:
   - drop scope the skeleton delivered;
   - fold in every follow-up;
   - add e2e criteria where a seam now exists;
   - fix dependencies and model fields;
   - propose new tasks for Phase 1 gaps.
   Then `python3 scripts/tasks.py validate` and `status`.
3. **Gate report** `docs/plan/gates/skeleton-gate.md` (coordinator): findings, the backlog changes, what needs a human, and a recommendation. It is reviewed by `code-reviewer` for accuracy against the repo.
4. **Fixes** the audit finds that are small and inside this task's remit, such as a marker naming the wrong task, go in this PR. Anything larger becomes a proposed task.

**Risk:** the revision is only as good as the follow-up trail. Each task's changelog cites the follow-up it came from.

## Follow-ups

All are in the gate report: the Phase 2 notes (section 3) and the seven owner decisions (section 6). New Phase 1 work is task files T-041, T-042 and T-043.
