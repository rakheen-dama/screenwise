# Lexicon files (format confirmed in T-004)

One CSV per language or variety: `en.csv` (English, `en-ZA` rows included), `af.csv`, `zu.csv`, `xh.csv`, `nso.csv`, `st.csv`, `ts.csv`, `ss.csv`, `ve.csv`, `nr.csv`, `hi-ZA.csv`, `tsotsitaal.csv`, `fanagalo.csv`. UTF-8, a header row exactly as below and in this order, comma-separated. Put double quotes around a field that contains a comma, a quote (written twice: `""`) or a line break. Empty lines are ignored; a line holding only spaces is reported. A synthetic example lives in `../examples/lexicon-synthetic.csv`.

Validation runs in `./scripts/verify.sh` and in CI (`DataDirectoryValidationTest`). To check your files on their own, run `./mvnw -pl screenwise-core test -Dtest=DataDirectoryValidationTest`. Problems are reported as `file:line: [id] rule` and never repeat the text of a field.

## Columns

"Who fills" says who must supply the value. **Curator** means the linguist or native-speaker consultant adding the row. **Reviewer** means the second person, who approves it.

| Column | Required | Values | Example | Who fills | Notes |
| --- | --- | --- | --- | --- | --- |
| `id` | yes | `LEX-<lang>-<number>` | `LEX-zu-0042` | Curator | Stable for life, never reused. Unique across every lexicon file. `<lang>` is a two- or three-letter code with an optional region (`zu`, `nso`, `en-ZA`), or `tsotsitaal` or `fanagalo`. `<number>` is 1 to 9 digits. Ids appear in validation messages, so they have no room for free text. |
| `term` | yes | text, lower case | `zzbadword` | Curator | Canonical spelling. May contain spaces for a multi-word term. |
| `variants` | no | `\|`-separated, lower case | `zzbadwerd\|zzbadwurd` | Curator | Known alternative spellings. Leave obfuscations (`zzb4dw0rd`) out: normalisation handles those. |
| `languages` | yes | `\|`-separated language tags | `zu\|xh` | Curator | A term offensive in several languages lists them all. Use a BCP 47 tag (`en`, `en-ZA`, `nso`). A variety with no code uses its lower-case name (`tsotsitaal`, `fanagalo`). |
| `category` | yes | one of `docs/design/07-taxonomy.md` 8.1 | `PROFANITY` | Curator | Upper case, exactly as in the taxonomy. |
| `target_group` | if `category` is `HATE_SPEECH` | one of 8.2 | `RACE` | Curator | May also be set for other categories where it adds meaning, e.g. `GENDER` on a threat. |
| `severity` | yes | `LOW`, `MEDIUM`, `HIGH`, `SEVERE` | `HIGH` | Curator, confirmed by Reviewer | `NONE` is not allowed in the lexicon. |
| `match_mode` | yes | `WHOLE_WORD`, `PREFIX`, `STEM`, `ANYWHERE` | `WHOLE_WORD` | Curator | `STEM` for roots inside agglutinated forms. |
| `fuzzy_tolerance` | yes | `0`, `1`, `2` | `0` | Curator | Edit distance allowed. Use `0` unless the term is HIGH or SEVERE **and** every spelling is long: `1` needs at least 6 characters, `2` at least 10. Short fuzzy terms would block innocent words. |
| `allow_phrases` | no | `\|`-separated | `zzbadword lime` | Curator | Innocent contexts that contain the term. Each phrase must contain the term or one of its variants (any case). A phrase binds with the entry's `match_mode` (a `WHOLE_WORD` entry's phrase must be whole words; a `STEM` entry's phrase also covers inflected forms), is also recognised run together (not when a phrase of three or more words is joined in only some places inside a longer name), survives obfuscation as the term does, and cancels only this entry. |
| `status` | yes | `DRAFT`, `ACTIVE`, `RETIRED` | `ACTIVE` | Reviewer sets `ACTIVE` | Only `ACTIVE` rows are screened. `RETIRED` rows stay in the file so their id is never reused. Rows whose provenance says `unreviewed` (T-045 drafts, and the ProfanityBench rows promoted on 2026-09-27) may be `ACTIVE` only because the seed import runs on test stacks alone; the import command refuses them, so a production import needs the reviewer's provenance first (`docs/runbook/import.md`). |
| `provenance` | yes | text | `consultant zu-2, 2026-10-02, interview` | Curator | Who supplied it, when, and the source, if any. |
| `notes` | no | text | `reclaimed in some communities` | Anyone | Context for reviewers. |

## Rules validation enforces

- The header is exactly the columns above, in order, and every row has 13 fields.
- No field starts or ends with a space. No `|` list has an empty item (`a||b`, or a trailing `|`).
- Enum columns use one of the listed values exactly, in upper case.
- Ids match the pattern and are unique across all lexicon files, candidates included.
- `term` and `variants` are lower case.
- The fuzzy tolerance, target group and allow-phrase rules in the table.
