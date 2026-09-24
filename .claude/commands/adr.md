---
description: Draft a new architecture decision record
argument-hint: "<short title>"
---

Draft an ADR titled "$ARGUMENTS".

1. Copy `docs/adr/0000-template.md` to the next number: `docs/adr/NNNN-<kebab-title>.md`.
2. Fill it in: context, the options considered honestly (at least two), the decision, consequences including what gets harder, and how we would know it was wrong.
3. Status is `proposed`. Add it to the index in `docs/adr/README.md`.
4. If it changes anything in `docs/design/` or `CLAUDE.md`, list those edits in the ADR but do not make them until a human accepts it.
