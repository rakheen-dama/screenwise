# data/: human-curated content

| Folder | Content | Owner | Format |
| --- | --- | --- | --- |
| `lexicon/` | Offensive terms with metadata, one file per language | Linguistic consultants, reviewed by two people | CSV, see `lexicon/README.md` |
| `restricted-names/` | Legally restricted names with legal basis | Legal owner | CSV, see `restricted-names/README.md` |
| `benign-vocab/` | Names, places and common words known to be fine | Engineering lead chooses sources; licences recorded | One token per line, see `benign-vocab/README.md` |
| `golden-set/` | Labelled test items that gate every change | Product and linguists | JSONL, see `golden-set/README.md` |
| `examples/` | Tiny synthetic files that pin the formats | Engineering | Same formats, synthetic tokens only |
| `candidates/` | Unverified DRAFT rows imported from external sources, awaiting native-speaker review; never loaded by the engine | Import scripts write, humans review and move accepted rows into `lexicon/` | Lexicon and benign formats with a few relaxations, see `candidates/README.md` |

Task T-004 confirmed the lexicon, restricted-name, benign-vocabulary and candidate formats (each folder's `README.md` documents every field, with an example and who must fill it); T-005 confirmed the golden set and its baseline (`golden-set/README.md`). `./scripts/verify.sh` and CI validate every lexicon, restricted-name, benign-vocabulary and candidate file under `data/`, and fail on any file of no known format. Golden-set files and `golden-set/baseline.json` are validated in the same run through the golden-set loader in core test support (it needs a JSON parser, which core main does not have). Run `./mvnw -pl screenwise-core test -Dtest=DataDirectoryValidationTest` to check the files alone. A file that matches no known format fails validation, so put new kinds of file here only with a task that teaches the validator about them.

Rules: keep the repository private; contribute by PR from a named person; never paste this content into issues, chats or logs. Agents do not author real content here on their own initiative; a task may ask for supervised drafting, marked as unreviewed (`data/CLAUDE.md`, ADR 0006 as amended on 2026-09-26).
