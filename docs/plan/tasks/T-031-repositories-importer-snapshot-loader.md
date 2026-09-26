---
id: T-031
title: "Data importer: command-line import with validation, idempotence, audit and the empty-lexicon readiness rule"
phase: 1
status: in_progress
owner: agent
model: opus
depends_on: [T-015]
human_gate: false
design_refs: [docs/design/10-data-model.md, docs/design/04-tier1-pipeline.md, docs/standards/sensitive-content.md]
---

## Goal

Get curated data from `data/` into Postgres safely and repeatably. The skeleton's start-up seed (T-011) becomes the importer an operator runs, and it is the Phase 1 way a lexicon change reaches production.

## Scope

**Delivered by the skeleton (T-011, T-013):** `SeedImport` validates a whole data root with the T-004 rules, imports ACTIVE lexicon, restricted-name and vocabulary rows, upserts by id, bumps `lexicon_version` once, fails start-up on any problem, and refuses to run outside the `e2e` profile; `SnapshotSource` reads ACTIVE rows and the version in one repeatable-read transaction; the console lists the lexicon.

**Remaining:**

- The importer as a command-line mode of the same jar (for example `--screenwise.import=<path>`): no web server, imports, prints a summary, exits non-zero on any problem. `SeedImport` becomes a thin caller of it under the `e2e` profile.
- Idempotent: importing the same files twice writes nothing and bumps no version (from T-011 follow-up; today every boot bumps it).
- Refuses any row that is not ACTIVE (the loaders already do); one version bump per import that changed something; `audit_log` rows for the import (actor, counts, version), never terms.
- Dry-run mode printing counts by category and language, and the cross-dataset findings from `DataSetValidator` (T-024's rule, when merged), never terms.
- Id-allocation guard (from T-013 follow-up 3; inbox question 2 still open): the importer never overwrites a row it did not create. A row whose `provenance` is not the importer's own prefix (the console writes `console:<user>`) with the same id fails the import naming the id, and nothing is written. That is safe under every inbox answer; the reserved-range rule, if chosen, is added to `data/lexicon/README.md` when the human answers.
- Empty-lexicon readiness (owner, inbox 2026-09-25, option B): the `snapshot` readiness indicator reports DOWN while the served snapshot has no ACTIVE lexicon entries, unless `screenwise.snapshot.allow-empty-lexicon` is true (default false). `prof-test` is seeded so nothing changes there; the prof-dev runbook says to set the property or import.
- Per-field size limit in `CsvReader` (from T-004 follow-up 5), since the command line reads operator-supplied files.
- `docs/runbook/import.md`: how to run it, dry run, what the exit codes mean.

## Out of scope

- Two-person activation in the console (T-042; the `SKELETON` markers on `LexiconEditor` and `LexiconConsoleProperties` are retargeted there).
- A console import action (Phase 2, with the editing suite).
- Loading policy profiles (T-043).

## Acceptance criteria

- [ ] Unit tests: idempotence (second import writes nothing, no version bump), refusal of DRAFT rows, one version bump per changed import, dry-run output contains no term text, the provenance guard fails and writes nothing, audit rows carry counts and ids only.
- [ ] Unit tests: readiness DOWN on an empty lexicon by default, UP when the property allows it, UP once entries are loaded.
- [ ] `e2e/tests/api/import.spec.ts`: the spec runs the importer as a one-off container against prof-test (`docker compose -f docker-compose.test.yml run --rm --no-deps app --screenwise.import=/seed-v2`, skipped outside prof-test) with a second synthetic data root under `e2e/fixtures/` mounted by the test compose file that adds one ACTIVE term; it then polls `/v1/screen` until that term is BLOCK with a higher lexicon version, well inside the 5-minute window; a second run of the same import changes no version.
- [ ] `./scripts/verify.sh` and `./scripts/e2e.sh` pass; the `SKELETON` marker on `SeedImport` is removed.

## Plan

**Shape.** The seed becomes the importer; both paths share one service.

- `lexicon.DataImport` (service): reads and validates a data root (moved from `SeedImport`), maps files to rows, and in one locked transaction (`ImportStore.locked`) compares them with what is stored, applies the ownership guard, writes only rows that differ, and, if anything changed, inserts one `lexicon_version` and one `audit_log` row (`data.import`, entity `lexicon_version:<v>`, counts and changed ids only). Dry run does the same work and rolls back, so its counts are exact and it writes nothing. Returns an `ImportReport` (counts by category, language, list type and vocabulary kind; inserted, updated, unchanged; version or none) whose printed lines never carry a term.
- Change detection happens in Java rather than in SQL, so idempotence and the guard are unit-tested against a fake store. Rows are compared as plain records (`LexiconRow` with its allow-phrases, `RestrictedRow`, `TokenRow`); `JdbcImportStore` only reads the stored rows for the imported ids and sources and upserts what it is given.
- Ownership guard: the importer writes `provenance` as `import:<file provenance>`. If a stored lexicon row with an imported id has any other provenance (the console writes `console:<user>`), the import fails naming the ids and writes nothing. Restricted names and vocabulary have no console path, so no guard. A database seeded before this change needs resetting (runbook).
- Rows that are not ACTIVE never reach the importer (the loaders drop them); rows absent from the files are left alone. Retiring a term by import is not supported yet (follow-up).
- `lexicon.DataImportCommand` (public): `ScreenwiseApplication.main` hands over when the arguments contain `--screenwise.import=<path>` (optional `--dry-run`). It starts a minimal context (`ImportContext`: DataSource, JDBC, transactions and Jackson auto-configuration listed explicitly; `DataImport`, `JdbcImportStore`, `AuditLog`), so there is no web server, engine, listener, writer, Flyway or scheduled job. It prints the report and exits 0 (imported or unchanged), 1 (data refused: validation problems or the guard; nothing written) or 2 (could not run: arguments, path, database). Actor `import`; the start-up seed stays `e2e`-only with actor `seed`, and `ConsoleUserProperties` reserves `import`.
- Readiness: `SnapshotReloader.Status` carries the number of ACTIVE lexicon entries served; the `snapshot` indicator is DOWN at zero unless `screenwise.snapshot.allow-empty-lexicon` (default false).
- `CsvReader`: a field longer than 4,096 characters is a syntax problem.

**Tests.** `DataImportTest` (fake store): first import writes and bumps once; the same import again writes nothing and bumps nothing; a changed term, phrase or token bumps once; DRAFT rows are not imported; the guard fails naming ids and writes nothing; audit maps carry counts and ids only; dry run rolls back and its lines hold no term. `DataImportCommandTest`: arguments, exit codes, output. `JdbcImportStoreTest` (mocked JDBC): SQL gets ids, sources and the prefix. Readiness tests. `CsvReaderTest`: the limit. `e2e/tests/api/import.spec.ts`: dry run, import of `e2e/fixtures/seed-v2` (one ACTIVE `zzimportterm`) through `docker compose run`, BLOCK at a higher version, second run unchanged.

**Risks.** Boot 4 auto-configuration class names in `ImportContext` (compile-checked); the one-off container inherits the app service's environment (seed path, `e2e` profile), harmless since the import context has neither the seed nor the guard; output mixed with log lines (import mode logs at WARN).

## Follow-ups
