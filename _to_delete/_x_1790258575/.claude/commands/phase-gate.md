---
allowed-tools: Bash(python3 scripts/tasks.py *)
description: Audit a phase against its exit criteria and write a gate report for human sign-off
argument-hint: "<phase number>"
model: fable
---

Run the gate for phase `$ARGUMENTS`.

!`python3 scripts/tasks.py status`

1. Read the phase's exit criteria in `docs/plan/ROADMAP.md`.
2. For each criterion, gather evidence from the repository: tests, benchmark output, golden-set report, CI runs. Run what needs running. A criterion without evidence is not met.
3. Audit quality across the phase, not just the last PR: run `./scripts/verify.sh`; sample five merged PRs and check tests prove the acceptance criteria; look for TODOs, suppressed warnings, skipped tests, stale design docs, dependencies added without justification.
4. Write `docs/plan/gates/phase-$ARGUMENTS-gate.md`: each criterion with MET or NOT MET and its evidence, quality findings, debt worth paying before the next phase, and a recommendation: PASS, PASS WITH CONDITIONS, or FAIL.
5. Create task files for anything that must be fixed. Open a PR titled `gate: phase $ARGUMENTS`. A human signs off by merging.
