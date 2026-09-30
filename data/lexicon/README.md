# Lexicon files (format confirmed in T-004)

One CSV per language or variety: `en.csv` (English, `en-ZA` rows included), `af.csv`, `zu.csv`, `xh.csv`, `nso.csv`, `st.csv`, `tn.csv`, `ts.csv`, `ss.csv`, `ve.csv`, `nr.csv`, `hi-ZA.csv`, `tsotsitaal.csv`, `fanagalo.csv`; and `all.csv` for universal terms (below). UTF-8, a header row exactly as below and in this order, comma-separated. Put double quotes around a field that contains a comma, a quote (written twice: `""`) or a line break. Empty lines are ignored; a line holding only spaces is reported. A synthetic example lives in `../examples/lexicon-synthetic.csv`.

Validation runs in `./scripts/verify.sh` and in CI (`DataDirectoryValidationTest`). To check your files on their own, run `./mvnw -pl screenwise-core test -Dtest=DataDirectoryValidationTest`. Problems are reported as `file:line: [id] rule` and never repeat the text of a field.

## Universal terms: `all.csv`

Some terms are offensive whatever language the text is in, even where the same spelling is an ordinary word in one language. List them once in `all.csv` instead of repeating every language tag on a row in a language file. The file has the same header and columns; its ids are `LEX-all-<number>` and its `languages` column reads exactly `all`.

Use `all.csv` when the term must be blocked in every language with no exceptions. Use a language file when the term is offensive in some languages and innocent in others, or when an innocent context (an allow-phrase) should cancel it. A universal entry:

- is never cancelled by an allow-phrase, so the column must stay empty;
- blocks, or scores as its severity says, even where the benign vocabulary lists its spelling (validation reports that token as an expected finding);
- sends a near miss on a benign word to REVIEW rather than dropping it (a near miss on any other word is judged as for any entry of that severity);
- is never weakened by the language the text is in.

A spelling (term or variant) may be ACTIVE in `all.csv` or in one language file, not both; validation refuses the pair and names both ids. Spellings are compared as written (after Unicode NFC), so keep variants that differ only in case or obfuscation out of both files. Universal terms are added here only, never through the console. To move a term, retire its row in one file and add a new row in the other.

## Columns

"Who fills" says who must supply the value. **Curator** means the linguist or native-speaker consultant adding the row. **Reviewer** means the second person, who approves it.

| Column | Required | Values | Example | Who fills | Notes |
| --- | --- | --- | --- | --- | --- |
| `id` | yes | `LEX-<lang>-<number>` | `LEX-zu-0042` | Curator | Stable for life, never reused. Unique across every lexicon file. `<lang>` is a two- or three-letter code with an optional region (`zu`, `nso`, `en-ZA`), or `tsotsitaal` or `fanagalo`. `<number>` is 1 to 9 digits. Ids appear in validation messages, so they have no room for free text. |
| `term` | yes | text, lower case | `zzbadword` | Curator | Canonical spelling. May contain spaces for a multi-word term. Write marks where the language writes them; see *Marks and spaces in a spelling* below. |
| `variants` | no | `\|`-separated, lower case | `zzbadwerd\|zzbadwurd` | Curator | Known alternative spellings. Leave obfuscations (`zzb4dw0rd`) out: normalisation handles those, and so it does a spelling that only drops the term's marks or runs its words together. |
| `languages` | yes | `\|`-separated language tags, or `all` | `zu\|xh` | Curator | A term offensive in several languages lists them all. Use a BCP 47 tag (`en`, `en-ZA`, `nso`). A variety with no code uses its lower-case name (`tsotsitaal`, `fanagalo`). `all` stands alone and only in `all.csv`, where every row has it. |
| `category` | yes | one of `docs/design/07-taxonomy.md` 8.1 | `PROFANITY` | Curator | Upper case, exactly as in the taxonomy. |
| `target_group` | if `category` is `HATE_SPEECH` | one of 8.2 | `RACE` | Curator | May also be set for other categories where it adds meaning, e.g. `GENDER` on a threat. |
| `severity` | yes | `LOW`, `MEDIUM`, `HIGH`, `SEVERE` | `HIGH` | Curator, confirmed by Reviewer | `NONE` is not allowed in the lexicon. |
| `match_mode` | yes | `WHOLE_WORD`, `PREFIX`, `STEM`, `ANYWHERE` | `WHOLE_WORD` | Curator | `STEM` for roots inside agglutinated forms. |
| `fuzzy_tolerance` | yes | `0`, `1`, `2` | `0` | Curator | Edit distance allowed. Use `0` unless the term is HIGH or SEVERE **and** every spelling is long: `1` needs at least 6 characters, `2` at least 10. Short fuzzy terms would block innocent words. |
| `allow_phrases` | no (empty in `all.csv`) | `\|`-separated | `zzbadword lime` | Curator | Innocent contexts that contain the term. Each phrase must contain the term or one of its variants (any case). A phrase binds with the entry's `match_mode` (a `WHOLE_WORD` entry's phrase must be whole words; a `STEM` entry's phrase also covers inflected forms), is also recognised run together (not when a phrase of three or more words is joined in only some places inside a longer name) and without its marks, survives obfuscation as the term does, and cancels only this entry. |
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
- `all` stands alone in `languages` and takes no region, there or in the id; a row has it exactly when its id is `LEX-all-<number>`. Every row of `all.csv` has it and no row of another lexicon file does (the synthetic examples in `../examples/` may mix, since they pin every row shape in one file). A row with `all` has no allow-phrases.
- A term or variant ACTIVE in `all.csv` is ACTIVE in no other lexicon file.

## Marks and spaces in a spelling

Input writes marks and spaces inconsistently, so every term, variant and allow-phrase is matched in four readings: as written, with its words run together, without its marks, and both. Running together drops spaces and punctuation only; a spelling with an emoji or a symbol between its words is never run together. Write the spelling the way the language writes it; you do not need a variant for each reading.

- `zzrôot` also matches `zzroot`, and `zzroot` also matches `zzrôot`.
- `zzbad word` also matches `zzbadword`, in every match mode.
- An allow-phrase `zzrôot lime` also cancels the term in `zzroot lime` and `zzrootlime`.

Only input spelled as the row spells it (case aside) counts as an exact match. A match that needs another reading scores as obfuscated input does: 0.9 instead of 1.0, which every built-in profile still blocks when the severity asks for it. When dropping the marks turns a term into an innocent word, validation lists every benign-vocabulary token that equals a term or variant once both lose their marks, as a finding by file, line and entry id. There is no clean fix for such a finding yet. An allow-phrase must contain the term, and one that reads the same without marks cancels the marked word too, so the choice is between accepting the block and changing or retiring the entry. Whether an entry can say its marks matter is an open question in `docs/plan/HUMAN-INBOX.md`.

Fuzzy tolerance counts a mark the input leaves off as one edit, so a marked fuzzy term typed without its mark has one edit less to spare.

A multi-word `STEM` or `ANYWHERE` term run together also matches inside a longer word. Prefer `WHOLE_WORD` for multi-word terms unless the words really do appear inside compounds.
