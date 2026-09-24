# 13. Measurement

The 90% target is measured as coverage at a fixed error rate: the share of inputs resolved by the first call, given that auto-decisions stay within the agreed false-allow and false-block limits. Most group names are plainly benign, so 90% is realistic early; the hard part is proving the error rate inside that 90%.

**How thresholds are set**

1. Take a labelled validation set that mirrors real traffic.
2. For each category and severity, find the lower threshold where the false-allow rate meets its limit, and the upper threshold where the false-block rate meets its limit.
3. Read off the share of inputs falling between the thresholds. That is the REVIEW rate; one minus it is single-call resolution.
4. If resolution is under 90%, the fix is better signals (vocabulary, lexicon, model), not looser thresholds.

**Metrics tracked**

| Metric | Source | Cadence |
| --- | --- | --- |
| Single-call resolution rate | Decision store | Daily, per client and text type |
| False-allow rate, by severity | Random audit of auto-ALLOWs | Weekly |
| False-block rate | Appeals plus random audit of auto-BLOCKs | Weekly |
| Precision and recall per category and language | Golden set | On every proposed change |
| Deep-review escalation rate | Deep-review store | Daily |
| Reviewer agreement | Double-reviewed items | Monthly |
| Latency p50, p95, p99 | Service metrics | Continuous |
| Drift: unknown-token rate, new-term candidates | Decision store | Weekly |

**Golden set.** A curated, versioned test set of a few thousand items covering every category, every official language, code-switched text, evasion patterns, known false-positive traps ("naaimasjien", "Riverbank Runners") and prompt-injection strings. It gates every lexicon, policy and model promotion. It grows from real mistakes: each confirmed production error is added.

**Per-language reporting** matters because an overall figure will hide weak languages. English and Afrikaans may sit at 97% resolution while Xitsonga sits at 70%; the dashboard must show that so lexicon and vocabulary work goes where it is needed.
