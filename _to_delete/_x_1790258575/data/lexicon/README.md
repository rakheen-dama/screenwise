# Lexicon files (draft format, confirmed in T-004)

One CSV per language or variety: `en.csv`, `af.csv`, `zu.csv`, `xh.csv`, `tsotsitaal.csv`. UTF-8, header row, comma-separated, double quotes around fields containing commas.

| Column | Required | Values | Notes |
| --- | --- | --- | --- |
| `id` | yes | `LEX-<lang>-<number>` | Stable for life; never reused |
| `term` | yes | text | Canonical spelling, lower case |
| `variants` | no | `\|`-separated | Known alternative spellings; obfuscations are handled by normalisation, do not list them |
| `languages` | yes | `\|`-separated BCP 47 codes | A term offensive in several languages lists them all |
| `category` | yes | see `docs/design/07-taxonomy.md` 8.1 | |
| `target_group` | if HATE_SPEECH | 8.2 | |
| `severity` | yes | LOW, MEDIUM, HIGH, SEVERE | |
| `match_mode` | yes | WHOLE_WORD, PREFIX, STEM, ANYWHERE | STEM for roots inside agglutinated forms |
| `fuzzy_tolerance` | yes | 0, 1, 2 | 0 for short terms; 1 or 2 only for long SEVERE or HIGH terms |
| `allow_phrases` | no | `\|`-separated | Innocent contexts that contain the term |
| `status` | yes | DRAFT, ACTIVE, RETIRED | |
| `provenance` | yes | text | Who supplied it, when, source if any |
| `notes` | no | text | Context for reviewers |
