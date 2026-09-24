---
id: T-004
title: Data file formats, loaders, validation and synthetic fixtures
phase: 0
status: done
owner: agent
model: opus
depends_on: [T-003]
human_gate: true
design_refs: [docs/design/04-tier1-pipeline.md, docs/design/08-restricted-names.md, docs/standards/sensitive-content.md, data/README.md]
---

## Goal

Humans need a stable, documented format to start filling in lexicon, restricted names and benign vocabulary. The engine needs loaders that reject bad data loudly.

## How to run

Run this task in an interactive session, not the headless loop: it edits files under `data/`, which needs a human's approval at the prompt.

## Scope

- Confirm or refine the draft formats in `data/*/README.md` and `data/examples/`. Any change to the draft needs human approval in the PR (that is why this task is `human_gate: true`).
- Core loaders that read from a `Reader`: `LexiconEntry`, `LexiconException` (allow-phrase), `RestrictedName`, `BenignVocabulary`. Line-numbered, entry-id-based error messages that never echo term text.
- A validation entry point runnable from Maven (test or exec) that checks every file under `data/` and fails on: duplicate ids, unknown enum values, fuzzy tolerance on short terms, allow-phrase that does not contain its term, missing legal basis.
- Validation covers `data/candidates/**` for format only (DRAFT rows may have empty target groups); the engine loaders and the importer in T-031 must refuse any row whose status is not ACTIVE.
- Shared synthetic fixtures for tests (`zzbadword`, `zzslur`, `zzmild`, `zzbrand` and obfuscations) in a reusable test-support location.

## Acceptance criteria

- [x] Example files load; each validation rule has a failing-case test. (`DataDirectoryValidationTest.theExampleFilesLoadForTheEngine`; one test per rule in `LexiconLoaderTest`, `RestrictedNameLoaderTest`, `BenignVocabularyLoaderTest`, `DataSetValidatorTest`, `CsvReaderTest`.)
- [x] Error messages identify file, line and entry id, and contain no term text (tested). (`problemsNameFileLineAndId`, `aMalformedIdIsNotRepeatedInTheProblem`, and `ProblemMessagesTest` (434 deterministic cases: every column alone and all together, in every shape), shown to fail when a message echoes a value.)
- [x] `data/*/README.md` documents every field with an example and states which fields humans must fill. (`lexicon/`, `restricted-names/`, `benign-vocab/`, new `candidates/`; golden set is T-005's.)
- [x] CI runs data validation as part of `verify`. (`DataDirectoryValidationTest` walks all of `data/` in the core Surefire run; shown to fail on a planted bad file with id-only output.)

## Plan

New package `za.co.screenwise.core.data` (pure Java, reads only from a `Reader`):

- `CsvReader` (package-private): RFC 4180 over a `Reader`, records carry the physical line they start on; BOM stripped, CRLF accepted, blank lines skipped, quoted fields may hold commas, quotes and newlines.
- Value types: `LexiconEntry`, `RestrictedName`, `BenignVocabulary`, enums `EntryStatus`, `MatchMode`, `RestrictedListType`, `RestrictedMatchRule`, `VocabularyKind`. Allow-phrases and exceptions stay `List<String>` on their entry (the matcher needs nothing more), so no separate `LexiconException` type. `toString` shows the id only, so logging an entry cannot leak a term.
- Loaders `LexiconLoader`, `RestrictedNameLoader`, `BenignVocabularyLoader`: `parse(source, reader)` returns every row plus every `DataProblem` (source, line, entry id, rule). `load(source, reader)` throws `DataValidationException` on any problem and returns only ACTIVE rows (DRAFT and RETIRED never reach the engine).
- `DataFileKind.classify(relativePath)` maps a path under `data/` to a format and rule set (curated, candidate, example, golden set skipped for T-005, docs ignored, anything else is a problem). `DataSetValidator` runs the per-file rules and the cross-file duplicate-id rule.
- Messages are built from rule text, column names and ids only; no field value is ever echoed, even an invalid enum value.
- `DataDirectoryValidationTest` (core tests) walks the real `data/` tree through the validator, so `verify` and CI fail on bad data. It can also be run alone: `./mvnw -pl screenwise-core test -Dtest=DataDirectoryValidationTest`.
- `SyntheticTokens` fixtures in `za.co.screenwise.core.testsupport`, published as a core test-jar so the app can use them later.

Rules (format refinements need human approval in the PR): exact header in order; no leading or trailing whitespace, no empty list items; enums closed; lexicon severity LOW to SEVERE; ids `LEX-<lang>-<n>`, candidates `<SOURCE>-<lang>-<n>`, restricted names `RN-<n>`, unique across files; language tags shaped like BCP 47, or a lower-case variety name where none exists (`tsotsitaal`, `fanagalo`); term lower case; fuzzy tolerance 1 needs 6 or more code points, 2 needs 10 or more, both need HIGH or SEVERE, and apply to every variant; allow-phrase contains its term or a variant; target group required for HATE_SPEECH except on candidate rows; candidate rows must be DRAFT; restricted names: qualifiers required with CONTAINS_WITH_QUALIFIER and refused otherwise, exceptions contain the name or an alias, legal basis and owner non-blank, `review_date` an ISO date; benign vocab: header `kind`, `languages`, `source`, `licence` required, tokens lower case, single token per line (candidate files may hold phrases), no duplicates.

Tests: one failing-case test per rule; a property test that no problem message contains the row's term (plain JUnit since jqwik was removed); CSV edge cases; the example files load; the architecture test still passes.

Risks: the candidates files are real content, so validation output must stay id-only (tested); a rule too strict for the candidates would turn the build red, so the rules were checked against counts from those files first (all rows pass except multi-word benign phrases, handled above).

## Follow-ups

Proposed; none blocks this task.

1. **Report benign tokens that are also lexicon terms** (the benign-vocab README promised it; left out as a cross-dataset check). Best done in T-024, where the vocabulary is merged; report by token line and entry id only.
2. **Make the fuzzy length limits configurable** (6 and 10 code points are constants on `LexiconLoader`). T-022 already says "a configured length"; it should read these constants rather than repeat them.
3. **App tests use the core test-jar** when they first need the synthetic fixtures (T-010/T-011): add `screenwise-core` with `<type>test-jar</type>`, `test` scope.
4. **233 of the 379 benign-vocabulary candidates are multi-word phrases.** Reviewers must split them before moving rows into `benign-vocab/`, which accepts one token per line. Human work, recorded here and in the PR.
5. **Per-field size limit in `CsvReader`** before the Phase 2 importer reads files from outside the repository (security-reviewer nit; today the files are in the repository and written by humans).
6. **Close the candidate id prefix and id language codes to fixed lists** (security-reviewer nit). Today a short term typed in capitals as a candidate prefix (`<TERM>-zu-1`), or a three-letter term as the language part, would form a well-formed id and be printed. Only `PB` exists today, so a closed list would cost a code change per new import source.
7. **`<lang>` in a lexicon id is not checked against the row's `languages`.** It is guidance only. Add the rule if curators want it.
