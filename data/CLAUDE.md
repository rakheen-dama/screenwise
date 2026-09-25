# data/ rules

Everything under `data/` is human-curated and legally or culturally sensitive.

- You do not author, extend, translate or "improve" lexicon entries, restricted names or golden-set items from your own knowledge. Humans and their linguistic consultants own the content.
- Exception (ADR 0006, amended 2026-09-25): you may add `DRAFT` rows to `restricted-names/restricted-names.csv`, each drawn from a public legal source (a statute, a gazetted regulation, a public register) cited in `legal_basis`. Never draft from model knowledge alone, never set `ACTIVE`, and never edit an `ACTIVE` row. The owner approves by setting `ACTIVE` in a reviewed PR.
- You may build and change tooling that reads these files, validate their format, and report problems you find in them to `docs/plan/HUMAN-INBOX.md`.
- The `examples/` files use synthetic tokens only and exist to pin the file formats. Format changes need human approval because people fill these files by hand.
- Never copy the contents of these files into logs, test names, assertion messages, commit messages or PR descriptions. Refer to entries by id.
