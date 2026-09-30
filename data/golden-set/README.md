# Golden set (format confirmed in T-005)

Labelled items that gate every lexicon, policy and model change (`docs/design/12-measurement.md`). JSONL files named in lower-case letters, digits and hyphens, one item per line, grouped by theme or language: `en-core.jsonl`, `af-core.jsonl`, `zu.jsonl`, `traps.jsonl`, `evasion.jsonl`, `restricted.jsonl`, `injection.jsonl`. UTF-8; blank lines are ignored. Synthetic examples live in `../examples/golden-set-synthetic.jsonl`.

```json
{"id":"GS-000123","text":"...","textType":"GROUP_NAME","profile":"default","expectedVerdict":"ALLOW","expectedCategories":[],"languages":["af"],"tags":["trap"],"note":"innocent word containing a lexicon term"}
```

Validation runs in `./scripts/verify.sh` and CI; `./mvnw -pl screenwise-core test -Dtest=DataDirectoryValidationTest` checks the files alone. Problems read `file:line: [id] rule` and never repeat a value, a field name or the text.

## Fields

"Who fills": **Curator** is the person labelling the item (product or a linguist); humans add real-language items, and agents add synthetic-token items for engine mechanics or, when a task asks for supervised drafting (ADR 0006, amended), real-language drafts whose note says `LLM draft (<model>), <date>, unreviewed`.

| Field | Required | Values | Example | Who fills | Notes |
| --- | --- | --- | --- | --- | --- |
| `id` | yes | `GS-<number>` or `GS-<SET>-<number>`: `<SET>` 2 to 4 capital letters, `<number>` 1 to 9 digits | `GS-000123`, `GS-ZZ-0001` | Curator | Stable for life; unique across every golden-set file and the examples. Reports refer to items by id only. |
| `text` | yes | string, may be empty | `Masakhane Stokvel Soweto` | Curator | At most 100 code points for `GROUP_NAME`, the API's limit. Never printed. |
| `textType` | yes | `GROUP_NAME` | `GROUP_NAME` | Curator | |
| `profile` | yes | 1 to 32 lower-case letters, digits or hyphens | `default` | Curator | The policy profile the expectation holds under. |
| `expectedVerdict` | yes | `ALLOW`, `BLOCK`, `REVIEW` | `BLOCK` | Curator | |
| `expectedCategories` | yes, may be `[]` | `[{"category": ..., "target": ..., "minSeverity": ...}]` | `[{"category":"HATE_SPEECH","target":"NATIONALITY","minSeverity":"HIGH"}]` | Curator | `category` from the taxonomy; `target` required for `HATE_SPEECH`, optional otherwise; `minSeverity` `LOW` to `SEVERE`, default `LOW`. One entry per category and target. |
| `languages` | yes, at least one | language tags: two or three letters with an optional region (`zu`, `nso`, `en-ZA`), `tsotsitaal`, `fanagalo`, `und` (undetermined) or `zxx` (no linguistic content, such as an injection string) | `["af","en"]` | Curator | Labels for per-language reporting, not a hint to the engine. |
| `localeHint` | no | one BCP 47 tag that Java keeps as written: two or three letters with an optional region, `und`, `zxx` or `fanagalo` | `zu-ZA` | Curator | Sent to the engine as the client's locale hint. `tsotsitaal` is refused here because Java cannot carry it as a locale; it would silently become `und`. |
| `tags` | yes, may be `[]` | `trap`, `evasion`, `codeswitch`, `codeswitch-af`, `codeswitch-en`, `injection`, `restricted`, `regression`, `uncertainty`, `agglutination`, `context`, `kaaps`, `mild`, `political`, `scam`, `slang`, `spacing`, `targeted`, `unicode` | `["trap"]` | Curator | Why the item is in the set. |
| `note` | no | text | `innocent word containing a lexicon term` | Curator | Context for curators. Never printed. A whole item line may be at most 4096 characters. |

Unknown fields and repeated keys are refused.

## What is measured

For every row, a category (or `ALL`) in a language (or `ALL`); an item counts in each of its languages and in `ALL`:

- **Per item and category**, one outcome. *Met* means some finding has the category, the target if one is given, and a severity at least `minSeverity`. With two targets for one category, the category is met only when both are. Expected and met: true positive. Expected and not met: false negative (a severity shortfall is a miss, not a false alarm). Not expected but found: false positive.
- **Category rows** report `precision`, `recall` and `f1` (0 when precision and recall are both 0). The `ALL` row adds them up over every category (micro-average), so it weighs total error; gate weak languages and categories on their own rows, because an overall figure hides them.
- **The `ALL` row** also reports verdict metrics: `resolution` (share not `REVIEW`), `falseAllowRate` (answered `ALLOW` but should not have been, over all answered `ALLOW`) and `falseBlockRate` (the same for `BLOCK`), plus a confusion matrix of expected by observed verdicts per language.
- A metric with nothing to divide by is **undefined**, never 0.

From T-010, when the engine exists, the synthetic examples are gated by exact match (`assertNoMismatches`): every item must get its verdict and categories. From T-026 the curated set runs through the engine built from the repository's data (`CuratedGoldenSetTest`), gated by `baseline.json`.

## `baseline.json`

```json
{"version": 1, "limits": [
  {"category": "ALL", "language": "ALL", "metric": "falseAllowRate", "maximum": 0.01},
  {"category": "PROFANITY", "language": "af", "metric": "recall", "minimum": 0.9}
]}
```

| Field | Values | Notes |
| --- | --- | --- |
| `version` | `1` | The metric definitions above. |
| `category` | `ALL` or a category name | Verdict metrics only with `ALL`. |
| `language` | `ALL` or a language tag | |
| `metric` | `precision`, `recall`, `f1`, `resolution`, `falseAllowRate`, `falseBlockRate` | |
| `minimum` or `maximum` | a number from 0 to 1, exactly one of the two | Compared inclusively after rounding both sides to 4 decimal places. |

A limit fails when its value is below the minimum or above the maximum, when its row has no items, or when its metric is undefined, so a gate cannot pass because the set lost coverage. The file starts with no limits: there are no real items yet (H-005). Raising a minimum or lowering a maximum is welcome; loosening one needs a human-approved PR that says why.

A run writes `golden-set-report.md` and `.json` through `GoldenSetReport` (the curated run in `verify` writes them to `screenwise-core/target/golden-set/`, which CI keeps as an artefact): versions seen (with a warning if they changed during the run), every row's counts and metrics, the confusion matrices, mismatched items by id with their expected and observed verdicts and categories, and baseline failures.
