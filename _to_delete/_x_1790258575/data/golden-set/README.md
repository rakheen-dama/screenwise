# Golden set (draft format, confirmed in T-005)

JSONL files, one item per line, grouped by theme: `en-core.jsonl`, `af-core.jsonl`, `traps.jsonl`, `evasion.jsonl`, `restricted.jsonl`, `injection.jsonl`.

```json
{"id":"GS-000123","text":"...","textType":"GROUP_NAME","profile":"default","expectedVerdict":"ALLOW","expectedCategories":[],"languages":["af"],"tags":["trap"],"note":"innocent word containing a lexicon term"}
```

| Field | Notes |
| --- | --- |
| `id` | Stable; reports refer to items by id only |
| `expectedVerdict` | ALLOW, BLOCK or REVIEW under the named profile |
| `expectedCategories` | `[{"category":"HATE_SPEECH","target":"NATIONALITY","minSeverity":"HIGH"}]` |
| `tags` | trap, evasion, codeswitch, injection, restricted, regression |

`baseline.json` holds the minimum precision, recall and resolution per category and language. Raising a baseline is welcome; lowering one needs a human-approved PR that says why.
