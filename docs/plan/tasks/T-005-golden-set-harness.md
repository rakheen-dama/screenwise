---
id: T-005
title: Golden-set format and metrics harness
phase: 0
status: in_progress
owner: agent
model: opus
depends_on: [T-003]
human_gate: false
design_refs: [docs/design/12-measurement.md, docs/standards/testing-strategy.md]
---

## Goal

A harness that runs a labelled set through any screener and reports precision, recall and single-call resolution by category and language, failing when a metric drops below a committed baseline.

## Scope

- JSONL format for `data/golden-set/*.jsonl` (id, text, expected verdict, expected categories, languages, tags, note); documented in `data/golden-set/README.md`.
- Harness in core test support, parameterised by a `Function<ScreeningRequest, ScreeningResult>` so it works before the engine exists.
- Metrics: per category and per language precision, recall, F1; resolution rate; confusion of verdicts. Baselines in `data/golden-set/baseline.json`.
- Report written to `target/golden-set-report.md` and `.json`. Output lists item ids, never item text.

## Out of scope

- Wiring to the real engine (T-026). Real-language items (H-005).

## Acceptance criteria

- [ ] With a stub screener and synthetic items, metrics are computed correctly (hand-checked cases in tests).
- [ ] A drop below baseline fails the build with a message naming the metric, category and language.
- [ ] Reports contain no item text (tested).
- [ ] The harness can also run against a base URL (calls `/v1/screen`) so the same code runs in-process in `verify` and against `prof-test` from the e2e script later.

## Plan

## Follow-ups
