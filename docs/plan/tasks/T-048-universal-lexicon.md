---
id: T-048
title: "Universal lexicon: one file for terms blocked in every language"
phase: 1
status: todo
owner: agent
model: opus
depends_on: [T-021, T-022]
human_gate: false
design_refs: [docs/design/04-tier1-pipeline.md, docs/design/07-taxonomy.md]
---

## Goal

Some terms are offensive whatever language the text is in, even where the same spelling is an ordinary word in one language. Curators need one place to list them, `data/lexicon/all.csv`, instead of repeating every language tag on a row in some other file. The engine must treat these rows as never ambiguous: no language, locale hint or benign-vocabulary listing weakens them.

Raised by the owner on 2026-09-27, after T-022.

## Scope

- **The file.** `data/lexicon/all.csv` has the normal lexicon header and columns. Its ids are `LEX-all-<number>`, and its `languages` column reads exactly `all`.
  - Make `all` a deliberate value, not an accident of the tag shape: `LanguageTag` names it.
  - The loader accepts `all` only alone and only in `all.csv`, and requires it there. A problem names the file and line.
  - The importer and the snapshot path (`JdbcImportStore`, `SnapshotRows`) carry the rows unchanged.
- **The meaning, stated once** in `LexiconEntry` (for example `isUniversal()`), so no caller compares strings:
  - **Locale hint.** Whatever T-026 decides the locale hint does to a lexicon signal, it never lowers the signal of a universal entry. Add this line to T-026's scope in the same PR.
  - **Benign vocabulary.**
    - An exact hit already beats the vocabulary (design 5.3), so nothing changes there.
    - `DataSetValidator.findings()` still reports a vocabulary token that is a universal spelling, but marks it as expected (the term is blocked by design), so reviewers can tell it apart from an accidental clash.
    - The fuzzy guard (T-022) keeps dropping near misses that are themselves listed benign words. Those are different words that happen to be close to the term, not the term.
  - **Allow-phrases** stay available and work as for any entry. An innocent context is still innocent; the curator decides whether to add one.
- **Precedence.** A spelling may appear in `all.csv` or in one language file, not both. The validator refuses a term or variant that is ACTIVE in `all.csv` and in another file, naming both ids. Moving a row between files is a curator action (retire in one file, add in the other).
- **Docs.**
  - `data/lexicon/README.md`: the file, when to use it rather than a language file, and the `all` value.
  - Design 5.2: universal entries, with a row in the metadata table.
  - `data/CLAUDE.md` if it lists the files.
- **Fixtures.** A synthetic universal row in `data/examples/lexicon-synthetic.csv` (for example `LEX-all-0001`, `zzeverywhere`), used by the unit tests and seeded in `prof-test` for one e2e case.

## Out of scope

- **Deciding which real terms are universal, and moving rows** (for example out of `en.csv`). The file ships with its header only, and curators fill it under H-002. The agent drafts rows only if a later task asks, under ADR 0006.
- **The locale hint's effect on other entries**, which is T-026's.
- **Any change to restricted names.**

## Acceptance criteria

- [ ] `all.csv` loads through the normal loader, importer and snapshot path.
- [ ] `languages` must read exactly `all` there, and `all` is refused anywhere else. Each refusal is reported by file and line.
- [ ] A spelling ACTIVE in `all.csv` and in a language file is refused, naming both ids.
- [ ] A universal entry blocks, or scores as its severity says, when its spelling is also a benign-vocabulary token. The vocabulary finding for it is marked as expected.
- [ ] `LexiconEntry` has one method that says an entry is universal. T-026's scope names it for the locale hint.
- [ ] `e2e/tests/api/screen.spec.ts`: the seeded synthetic universal term, which the seeded vocabulary also lists, is blocked through `/v1/screen`.
- [ ] README, design 5.2 and the examples are updated; `./scripts/verify.sh` passes.

## Plan

(The implementing agent writes this before coding.)

## Follow-ups

(Proposed new tasks discovered while working.)
