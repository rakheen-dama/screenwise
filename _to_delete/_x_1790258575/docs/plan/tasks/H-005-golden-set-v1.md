---
id: H-005
title: Golden set v1, about 1,000 labelled items
phase: 0
status: todo
owner: human
depends_on: []
---

## Goal

The human-curated test set that gates every lexicon, policy and model change, in the format from T-005 (`data/golden-set/README.md`).

## Checklist

- [ ] Coverage: every category, the four launch languages, code-switched text, evasion patterns, innocent-word traps, restricted-name true and false positives, prompt-injection strings.
- [ ] Each item: text, expected verdict under the default profile, expected categories, language tags, note.
- [ ] Commit `baseline.json` thresholds with the engineering lead once the engine exists (T-026).
