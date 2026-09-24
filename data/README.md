# data/: human-curated content

| Folder | Content | Owner | Format |
| --- | --- | --- | --- |
| `lexicon/` | Offensive terms with metadata, one file per language | Linguistic consultants, reviewed by two people | CSV, see `lexicon/README.md` |
| `restricted-names/` | Legally restricted names with legal basis | Legal owner | CSV, see `restricted-names/README.md` |
| `benign-vocab/` | Names, places and common words known to be fine | Engineering lead chooses sources; licences recorded | One token per line, see `benign-vocab/README.md` |
| `golden-set/` | Labelled test items that gate every change | Product and linguists | JSONL, see `golden-set/README.md` |
| `examples/` | Tiny synthetic files that pin the formats | Engineering | Same formats, synthetic tokens only |
| `candidates/` | Unverified DRAFT rows imported from external sources, awaiting native-speaker review; never loaded by the engine | Import scripts write, humans review and move accepted rows into `lexicon/` | Lexicon format, status DRAFT |

The formats here are drafts. Task T-004 (formats, loaders, validation) and T-005 (golden set) confirm or refine them, with human approval, before people start filling files in earnest.

Rules: keep the repository private; contribute by PR from a named person; never paste this content into issues, chats or logs. Agents do not author real content here (`data/CLAUDE.md`, ADR 0006).
