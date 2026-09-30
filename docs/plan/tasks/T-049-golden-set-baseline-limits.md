---
id: T-049
title: Golden-set baseline limits and mismatch triage by cause
phase: 1
status: todo
owner: agent
model: opus
depends_on: [T-026, T-040]
human_gate: false
design_refs: [docs/design/12-measurement.md, data/golden-set/README.md, docs/plan/gates/phase-1-gate.md]
---

## Goal

Make the curated golden set a real gate. `data/golden-set/baseline.json` commits no limits, so `CuratedGoldenSetTest` cannot fail on a regression although 735 curated items exist (Phase 1 gate, criterion 1b). Commit limits that hold today, so any lexicon, vocabulary, policy or engine change that lowers a metric fails `verify`, and give the H-002 and H-005 reviewers a triage of every mismatch by cause and id, so they know which gaps are data and which are engine.

## Scope

- **Ratchet limits.** From the report `verify` writes to `screenwise-core/target/golden-set/golden-set-report.json` on `main`, write limits into `baseline.json`: for `ALL/ALL`, `recall` minimum, `resolution` minimum, `falseAllowRate` maximum and `falseBlockRate` maximum; for every `ALL/<language>` row with at least 20 items, `recall` minimum and `falseAllowRate` maximum; for every `<category>/ALL` row with at least 20 items, `recall` minimum. Each value is today's metric rounded to two decimals in the direction that keeps the limit satisfied (minimums down, maximums up). Never looser than measured. Set the limits after the owner's T-022 and T-047 inbox answers if they have landed; otherwise note in the PR which items those answers would move.
- **Coverage test.** A unit test proves the committed baseline covers those rows (fails if a limit is missing for a row that qualifies, or if the file goes back to empty), so the gate cannot quietly become vacuous again.
- **Triage report.** Extend the golden-set reporting in `screenwise-core/src/test/.../testsupport/goldenset/` to write `target/golden-set/triage.md` alongside the report: every mismatched item by id, grouped by cause, computed from the `ScreeningResult`: `no signal` (expected BLOCK or REVIEW, nothing fired: a lexicon or restricted-name gap), `signal below threshold` (fired but the policy did not cross: tuning or severity), `wrong category` (verdict right, category or target wrong), `over-block` (expected ALLOW, something fired: allow-phrase or vocabulary gap), `over-review` (expected ALLOW, resolved REVIEW: coverage). Counts per cause, language and category first, then ids. Texts and terms are never written.
- `data/golden-set/README.md`: replace the "no real items yet" sentence with the ratchet rule and the triage report's location; say that loosening a limit is a human-approved PR.
- Record the limits and the triage counts in the PR body so the reviewers of H-002 and H-005 can start from them.

## Out of scope

- Authoring or editing lexicon, restricted-name or golden-set rows (ADR 0006; H-002, H-003, H-005).
- Changing `DERIVED_SCORE`, `FUZZY_SCORE` or any policy threshold (T-026 follow-up 4, with a human).
- Design targets per severity tier (`01-scope-requirements.md` section 2): the ratchet records where we are, not where we must be.

## Acceptance criteria

- [ ] `data/golden-set/baseline.json` holds limits for `ALL/ALL`, every `ALL/<language>` row with at least 20 items and every `<category>/ALL` row with at least 20 items, each at or tighter than the metric measured on `main` at the branch point, and `CuratedGoldenSetTest` passes.
- [ ] A unit test fails when a qualifying row has no limit, or when `limits` is empty, proven by a fixture.
- [ ] Tightening any committed limit by 0.01 in a scratch copy (raising a minimum, lowering a maximum) makes `CuratedGoldenSetTest` fail (shown once in the PR, then reverted).
- [ ] `target/golden-set/triage.md` is written by the curated run with counts per cause and the ids per cause; a unit test over synthetic items proves each cause is classified correctly; no text or term appears in it.
- [ ] `data/golden-set/README.md` describes the ratchet and the triage report.
- [ ] `./scripts/verify.sh` passes.

## Plan

(The implementing agent writes this before coding.)

## Follow-ups

(Proposed new tasks discovered while working.)
