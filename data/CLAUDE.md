# data/ rules

Everything under `data/` is human-curated and legally or culturally sensitive.

- You do not author, extend, translate or "improve" lexicon entries, restricted names or golden-set items on your own initiative. Humans and their linguistic consultants own the content. Since 2026-09-26 (ADR 0006, amended) a task may ask you to draft rows: then every row's provenance reads `LLM draft (<model>), <date>, unreviewed`, the PR is the human review, and you say which languages you are unsure of.
- You may build and change tooling that reads these files, validate their format, and report problems you find in them to `docs/plan/HUMAN-INBOX.md`.
- The `examples/` files use synthetic tokens only and exist to pin the file formats. Format changes need human approval because people fill these files by hand.
- Never copy the contents of these files into logs, test names, assertion messages, commit messages or PR descriptions. Refer to entries by id.
