# Restricted names (draft format, confirmed in T-004)

File: `restricted-names.csv`. UTF-8, header row.

| Column | Required | Values | Notes |
| --- | --- | --- | --- |
| `id` | yes | `RN-<number>` | Stable for life |
| `name` | yes | text | As commonly written |
| `aliases` | no | `\|`-separated | Abbreviations, former names |
| `list_type` | yes | IMPERSONATION, STATUTORY, PROTECTED_MARK, CLIENT_BRAND | |
| `match_rule` | yes | EXACT, CONTAINS_WORD, CONTAINS_WITH_QUALIFIER | |
| `qualifiers` | if rule needs them | `\|`-separated | Words that must also appear, e.g. official, support, grants |
| `exceptions` | no | `\|`-separated phrases | Innocent phrases that contain the name |
| `legal_basis` | yes | text | Statute, trademark number or contract |
| `owner` | yes | text | Who answers for this entry |
| `review_date` | yes | YYYY-MM-DD | When it must be re-confirmed |
| `status` | yes | DRAFT, ACTIVE, RETIRED | |
