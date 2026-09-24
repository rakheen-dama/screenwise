---
allowed-tools: Bash(python3 scripts/tasks.py *)
description: Break a roadmap phase into task files for human approval (run on Fable)
argument-hint: "<phase number>"
model: fable
---

Plan phase `$ARGUMENTS` of `docs/plan/ROADMAP.md`.

!`python3 scripts/tasks.py status`

Use the `architect` subagent's standards (or delegate to it). Steps:

1. Read the roadmap entry for the phase, its exit criteria, the design sections it names, all ADRs, and the `PROGRESS.md` entries from the previous phase, so the plan reflects the code as it is, not as it was imagined.
2. List the decisions this phase needs from humans. Put each in `docs/plan/HUMAN-INBOX.md` and create `H-` task files for human-owned inputs.
3. Write task files `docs/plan/tasks/T-xxx-<slug>.md` from `_TEMPLATE.md`, ids continuing in the phase's number range. One PR each, testable acceptance criteria, cited design sections, true dependencies, a model.
4. Write any ADRs the phase needs as `proposed`.
5. Run `python3 scripts/tasks.py validate`.
6. Open a PR titled `plan: phase $ARGUMENTS` on branch `plan/phase-$ARGUMENTS`. Do not start any of the tasks. A human approves the plan by merging it.

Finish with: number of tasks, the critical path, human inputs needed and by when, the biggest risk.
