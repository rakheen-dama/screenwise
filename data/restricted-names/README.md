# Restricted names (format confirmed in T-004)

File: `restricted-names.csv`. UTF-8, a header row exactly as below and in this order, comma-separated. Quote a field that contains a comma, a quote or a line break. A synthetic example lives in `../examples/restricted-names-synthetic.csv`.

Validation runs in `./scripts/verify.sh` and in CI; run `./mvnw -pl screenwise-core test -Dtest=DataDirectoryValidationTest` to check the file on its own. Problems are reported as `file:line: [id] rule`.

## Columns

"Who fills": **Legal** proposes entries. That is the owner, or an agent drafting `DRAFT` rows from a cited public legal source (ADR 0006, amended 2026-09-25). **Approver** is the second person, and here that is the owner. Only the approver sets `ACTIVE` (edits need two people, `docs/design/08-restricted-names.md`).

| Column | Required | Values | Example | Who fills | Notes |
| --- | --- | --- | --- | --- | --- |
| `id` | yes | `RN-<number>` | `RN-0007` | Legal | Stable for life, never reused, unique. 1 to 9 digits. |
| `name` | yes | text | `zzagency` | Legal | As commonly written; case does not matter for matching. |
| `aliases` | no | `\|`-separated | `zza\|zz agency` | Legal | Abbreviations, former names. |
| `list_type` | yes | `IMPERSONATION`, `STATUTORY`, `PROTECTED_MARK`, `CLIENT_BRAND` | `IMPERSONATION` | Legal | |
| `match_rule` | yes | `EXACT`, `CONTAINS_WORD`, `CONTAINS_WITH_QUALIFIER` | `CONTAINS_WITH_QUALIFIER` | Legal | `EXACT`: the whole text is the name. `CONTAINS_WORD`: the name appears as a whole word. `CONTAINS_WITH_QUALIFIER`: that, plus a qualifier. |
| `qualifiers` | with `CONTAINS_WITH_QUALIFIER`, and only then | `\|`-separated | `official\|support\|grants` | Legal | Words that must also appear. Refused with the other rules, where they would be ignored. |
| `exceptions` | no | `\|`-separated phrases | `zzbrand fan club` | Legal | Innocent phrases. Each must contain the name or an alias (any case). |
| `legal_basis` | yes | text | `Banks Act s11; TM 2019/01234` | Legal | Statute, trademark number or contract. |
| `owner` | yes | text | `legal team` | Legal | Who answers for this entry. A role, not a person. |
| `review_date` | yes | `YYYY-MM-DD` | `2027-01-01` | Legal | When it must be re-confirmed. Must be a real date. |
| `status` | yes | `DRAFT`, `ACTIVE`, `RETIRED` | `ACTIVE` | Approver sets `ACTIVE` | Only `ACTIVE` rows are screened. |

Validation also refuses leading or trailing spaces in any field and empty `|` list items.
