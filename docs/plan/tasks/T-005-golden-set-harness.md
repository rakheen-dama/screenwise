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

Test support, package `za.co.screenwise.core.testsupport.goldenset`, published in the core test-jar:

- **Format** (`data/golden-set/README.md`): one JSON object per line. Fields:
  - `id`: `GS-[<SET>-]<number>`, closed shape.
  - `text`: string, may be empty.
  - `textType`, `profile` and `expectedVerdict`.
  - `expectedCategories`: `[{category, target?, minSeverity?}]`, at most one entry per category, `target` required for HATE_SPEECH.
  - `languages`: closed tag shape, the same as lexicon ids, shared through a new public `LanguageTag` in `core.data`.
  - `tags`: a closed set.
  - `note`: optional.
  - Unknown fields and duplicate keys are refused, and ids are unique across files.
  - `GoldenSetLoader` reports problems as `file:line: [id] rule` and never echoes a value; Jackson's messages quote the source, so they are replaced.
- **Types:**
  - `GoldenItem` and `ExpectedCategory`.
  - `Observed(verdict, findings)`, where each finding is a category, an optional target and a severity. `Observed.of(ScreeningResult)` maps signals; severity NONE is "checked, clean" and is not a finding.
- **Harness:** `GoldenSetHarness.run(items, Function<ScreeningRequest, ScreeningResult>)` adapts to `runObserved(items, Function<ScreeningRequest, Observed>)`, so the in-process engine and the API share the metrics code.
- **Metrics:** computed per cell (category or ALL) × (language or ALL); an item counts in each of its languages and in ALL.
  - Per category C: TP when the item expects C and a finding matches it (same category, the target if given, severity at least `minSeverity`, default LOW); FN when expected but not matched; FP when a finding of C exists but does not match.
  - `precision`, `recall`, `f1`. The ALL row is micro-averaged.
  - `resolution`: the share of items not REVIEW.
  - `verdictAccuracy`: the share with the expected verdict. For a category row, over the items expecting C.
  - A metric with a zero denominator is undefined, never 0.
  - A verdict confusion matrix per language.
- **Baseline** (`data/golden-set/baseline.json`): `{"minimums":[{category, language, metric, minimum}]}`. It is validated, and it starts empty because no real items exist yet (H-005).
  - A minimum fails if its cell is missing, its metric is undefined, or its value is below the minimum.
  - `assertMeetsBaseline()` throws with one line per failure: metric, category, language, value, minimum.
- **Report:** `target/golden-set-report.md` and `.json`: cells, the confusion matrix, misclassified item ids with their expected and actual verdict and categories, and baseline failures. No text or notes, tested.
- **HTTP:** `HttpScreener` (java.net.http, test code only) POSTs `/v1/screen` and maps `verdict` and `categories` to `Observed`; unknown categories are ignored, and a non-2xx fails with the status only. Unit-tested against a JDK `HttpServer` stub. Wiring it into `scripts/e2e.sh` is T-014's.
- **In `verify`:** `DataDirectoryValidationTest` validates every golden-set file and the baseline. The synthetic items run through a stub screener in the harness tests; the real engine run arrives in T-010/T-026.
- **Dependency:** Jackson 3 (`tools.jackson.core:jackson-databind`, from the Boot BOM), core **test** scope only; core main stays JDK only.

Risks: text leaking through Jackson exceptions or the report (tested); metric definitions humans disagree with (documented in the README, for review in the PR).

## Follow-ups
