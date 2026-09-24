# Candidates: unreviewed imports

Rows imported from external sources, waiting for native-speaker review. **The engine never loads these files**, and the loaders and the importer (T-031) refuse any row that is not `ACTIVE`.

One folder per source, for example `profanitybench/`. The files use the formats in `../lexicon/README.md` and `../benign-vocab/README.md`, with these differences:

| Rule | Curated files | Candidates |
| --- | --- | --- |
| Lexicon `id` | `LEX-<lang>-<number>` | `<SOURCE>-<lang>-<number>`, `<SOURCE>` being 2 to 8 capital letters, e.g. `PB-zu-12` |
| Lexicon `status` | `DRAFT`, `ACTIVE`, `RETIRED` | `DRAFT` only |
| `target_group` on `HATE_SPEECH` | required | may be empty |
| Benign vocabulary lines | one token | may be a multi-word phrase |

Any `.csv` here is read as a lexicon candidate and any `.txt` as a benign-vocabulary candidate. Every other rule applies, and validation checks these files in `./scripts/verify.sh` like the rest of `data/`. Import scripts write here; humans review rows, give accepted ones a `LEX-` id and complete values, and move them into `../lexicon/`. Candidate and lexicon ids are checked for uniqueness together.
