---
id: T-005
title: Golden-set format and metrics harness
phase: 0
status: done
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

- [x] With a stub screener and synthetic items, metrics are computed correctly (hand-checked cases in tests). (`GoldenSetHarnessTest`: six items with every number worked out by hand in its header; `BaselineTest` for rounding.)
- [x] A drop below baseline fails the build with a message naming the metric, category and language. (`BaselineTest.aDropBelowAMinimumNamesMetricCategoryAndLanguage`, `aRiseAboveAMaximumFails`, `aMissingRowFails`, `anUndefinedMetricFails`.)
- [x] Reports contain no item text (tested). (`GoldenSetReportTest.writesMarkdownAndJsonNamingItemsByIdOnly`: markers in text and notes, both files. The loader and baseline leak tests cover problems too.)
- [x] The harness can also run against a base URL (calls `/v1/screen`) so the same code runs in-process in `verify` and against `prof-test` from the e2e script later. (`HttpScreenerTest` against the JDK's `HttpServer`, including a full harness run; wiring into `scripts/e2e.sh` is a follow-up for T-014.)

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

**Amended after the architect's review (PROCEED_WITH_CHANGES):**

1. **Counting:** one outcome per item and category. *Matched* means any finding satisfies the category, the target if given, and severity at least `minSeverity`. Expected and matched is a TP; expected and not matched is an FN; not expected but a finding of that category exists is an FP. A severity shortfall is therefore an FN only.
2. **Verdict metrics:** `falseAllowRate` = observed ALLOW whose expected verdict is not ALLOW, over observed ALLOW. `falseBlockRate` works the same way for BLOCK. These, `resolution` and the confusion matrix live on `category = ALL` rows only. `verdictAccuracy` is dropped. Precision, recall and F1 live on category rows.
3. **Languages:** at least one is required. `und` (undetermined) and `zxx` (no linguistic content) cover the rest. The synthetic example is fixed to match (a format change, for human approval).
4. **`expectedCategories`** is unique on (category, target).
5. **`Observed`** carries `Optional<Versions>`. The report prints the versions seen and flags more than one.
6. **`HttpScreener`:** filters severity NONE, takes an optional bearer token, and fails with the item id and the status.
7. **Baseline:** `DataFileKind.GOLDEN_SET_BASELINE` covers `golden-set/baseline.json`. The file has `"version": 1`. Each entry has exactly one of `minimum` or `maximum`, compared inclusively after rounding to 4 decimal places.
8. **Exact-match gate:** `mismatches()` and `assertNoMismatches()` gate `data/examples` by exact match; `data/golden-set` is gated by the baseline.
9. **Reuse:** `GoldenItem` has a public constructor, and `findDataDirectory()` moves to test support as `DataDirectory.find()`.
10. **Length cap:** GROUP_NAME text is at most 100 code points, as at the API.
11. **Leak test:** covers every field and shape, including unknown fields and duplicate keys.
12. **`localeHint`:** an optional field, passed to the request.
13. **HTTP entry point:** the base-URL runner is not wired into `scripts/e2e.sh` here. That is a T-014 follow-up, because a Maven run against a live URL needs a decision under ADR 0007. The tag vocabulary (`uncertainty` added) goes to the inbox as product-owned.

Risks: text leaking through Jackson exceptions or the report (tested); metric definitions humans disagree with (documented in the README, for review in the PR).

## Follow-ups

Proposed; none blocks this task.

1. **T-014: run the golden set against `prof-test`.** `HttpScreener` exists; the entry point does not. `scripts/e2e.sh` runs Playwright, so either add a Maven invocation, or a JUnit class selected only by that script, and say how it fits ADR 0007's two layers. Also decide caching: the API returns the cached decision for identical normalised text, so a run after a lexicon bump can measure old answers. The report's "versions changed" warning will show it. Send a unique `clientRef` per run, or bypass the cache under the `e2e` profile.
2. **T-010: gate the synthetic examples** with `GoldenSetHarness.run(items, engine::screen).assertNoMismatches()`, and write the report to `target/` with `GoldenSetReport.write`. `DataDirectory.find()` locates `data/`.
3. **T-026: add a `loadAll(Path)` helper** when the engine run needs every golden-set file, rather than a second copy of the directory walk in `DataDirectoryValidationTest`. Keep engine exceptions free of screened text: the harness attaches the screener's exception as the cause.
4. **Minimum support per baseline row.** A limit on a row with three items is noise. When H-005 lands, consider a `minItems` field so a limit applies only once its row has enough support.
5. **Human decisions on labelling** (tags, `und`/`zxx`, the false-allow definition) are in `HUMAN-INBOX.md`.
