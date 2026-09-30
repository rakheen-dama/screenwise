---
id: T-040
title: Phase 1 gate review
phase: 1
status: done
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

- [x] Every Phase 1 exit criterion is marked MET or NOT MET with evidence a human can re-run. (`docs/plan/gates/phase-1-gate.md`, section 2: commands, test names, spec titles, CI run and job ids, ruleset id; Phase 0's "H-006 answered" included.)
- [ ] A human merges the gate PR. Then run `/plan-phase 2`.

## Plan

1. Branch, set `in_progress`, read `phase-gate.md`, the ROADMAP criteria, the inbox and the recent `PROGRESS.md` entries.
2. Run `./scripts/verify.sh`; probe Docker once (it hangs on this machine), so e2e evidence is CI's `e2e` job on `main` with run and job ids.
3. Five read-only subagent audits in parallel: SKELETON markers and hard-rule enforcement; design-doc and module `CLAUDE.md` drift; five sampled merged PRs against their acceptance criteria; quality debt (skips, suppressions, thresholds, dependencies, gating); Phase 2 backlog and open inbox items.
4. Gather criterion evidence directly: `baseline.json`, the golden-set report `verify` writes, `perf/thresholds.json` and T-038's numbers, the reload, redaction and security spec titles and their lines in the CI e2e log, the `main` ruleset's required checks, e2e step durations, T-039's artefacts, H-006's open points.
5. Write `docs/plan/gates/phase-1-gate.md`, propose tasks for what must be fixed (T-049, T-050, T-051), tick what is proven, PROGRESS entry, PR `gate: phase 1`.

## Follow-ups

- **T-049** golden-set baseline limits and triage by cause (must land first; exit criterion 1b).
- **T-050** docs drift, build guards, jackson check, ADR 0009 status on the owner's word.
- **T-051** timing tests out of `verify --fast` (T-026 follow-ups 1 and 2).
- Human-edited files the gate cannot touch: `.github/workflows/ci.yml` comment about `e2e` being required (it is, ruleset 23943426); `perf.yml` for engine numbers on the CI runner class (T-038 follow-up 1); caching the image build or moving the scan to its own step as the e2e step nears 10 minutes (T-039 follow-up 3).
- Owner decisions listed in the gate report, section 8: runbooks and the console-less shadow mode (T-039), H-006's two open points, ADR 0009, the T-022 and T-047 inbox items, the hosting target.
