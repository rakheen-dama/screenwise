# Importing curated data

Curated lexicon, restricted-name and benign-vocabulary files reach a database through the import, a command-line mode of the application jar (T-031). It is how a lexicon change reaches production in Phase 1: a data PR is reviewed and merged, then an operator imports the merged `data/` tree. The running service picks the change up without a restart (the new `lexicon_version` row notifies every instance; `docs/runbook/operations.md`, Snapshot reload).

## Running it

```bash
java -jar screenwise-app.jar --screenwise.import=<data root> --operator=<your name> --revision=<git commit> [--dry-run]
```

Import only a checkout of a merged `main` commit, and give that commit as `--revision` (required, except for a dry run): the data PR's review is the approval, and the audit row records the operator, the revision and a SHA-256 digest of the files, so it leads back to the PR. The report prints the same digest.

The data root is laid out like `data/`: `lexicon/*.csv`, `restricted-names/*.csv`, `benign-vocab/*.txt` (or `examples/...`). The database is configured exactly as for the service (`SPRING_DATASOURCE_URL`, `_USERNAME`, `_PASSWORD`); other `--spring...` arguments work too. The import starts only the database connection: no web server, engine, scheduled jobs or migrations, so the service must already have migrated the schema. It writes its report to the log (logger `screenwise.import`), in the service's log format, so a run as a Kubernetes Job or container lands in the same log pipeline.

From a checkout, against prof-dev (with the `SPRING_DATASOURCE_*` variables from `prerequisites.md`):

```bash
./mvnw -q -pl screenwise-app -am package
mkdir -p /tmp/screenwise-examples && cp -R data/examples /tmp/screenwise-examples/
java -jar screenwise-app/target/screenwise-app-*.jar --screenwise.import=/tmp/screenwise-examples --operator="$USER" --dry-run
java -jar screenwise-app/target/screenwise-app-*.jar --screenwise.import=/tmp/screenwise-examples --operator="$USER" --revision="$(git rev-parse HEAD)"
```

The synthetic examples are the only data that imports today: the real files under `data/` are still marked `unreviewed` (T-045) and are refused until H-002 to H-004 review them.

**Always dry-run first.** A dry run validates, reads the database, compares, and reports exactly what an import would change, then writes nothing.

## What it does

1. Validates the whole tree with the rules in `data/*/README.md` (the same checks as `verify`). Any problem stops it before the database is touched. Symbolic links are a problem too: only files committed as files are read.
2. Reads ACTIVE rows only; DRAFT and RETIRED rows in the files are skipped. Candidates and golden sets are not engine data and are never imported.
3. Refuses rows marked `unreviewed` (the word, any case, anywhere in a lexicon `provenance`, a restricted name's `legal_basis` or a vocabulary `# source:`; so write "reviewed by X", not "was unreviewed until"), naming them: a production import needs the reviewer's provenance first (`data/lexicon/README.md`, ADR 0006). Only the `e2e` start-up seed on test stacks may import them.
4. Refuses to overwrite a lexicon row it did not create. Imported rows carry the provenance `import:<file provenance>`; if a stored row with an imported id has any other provenance (the console writes `console:<user>`), the import fails naming the ids. Give the file rows new ids.
5. Compares every row with the stored one and writes only those that differ. If anything changed, it records one new `lexicon_version` (actor `import`, `approved_by` empty: the PR was the approval) and one `audit_log` row (`data.import` on `lexicon_version:<n>`, holding the operator, revision, file digest, changed ids and counts, never terms), all in one transaction. If nothing changed, it writes nothing at all: running the same import twice is safe.

The whole run, a dry run included, holds an exclusive lock on `lexicon_version`, so console adds and activations wait until it finishes (seconds for today's data). The database role needs read and write access to the lexicon, restricted-name and vocabulary tables, and insert on `lexicon_version` and `audit_log`.

Rows that are in the database but not in the files are left alone. **Retiring a term by import is not supported yet**: a RETIRED row in a file does not retire the stored row (a follow-up task).

## Output and exit codes

The report lists what changed and the ACTIVE rows in the files by category, language, list type and vocabulary kind, never a term (numbers illustrative):

```
Imported as lexicon version 7
lexicon entries: 105 (3 new, 1 changed, 101 unchanged)
  by category: HATE_SPEECH 38, INSULT 12, PROFANITY 41, ...
  by language: af 28, en 50, xh 27, zu 20
restricted names: 18 (0 new, 0 changed, 18 unchanged)
  ...
```

| Exit code | Meaning | What to do |
| --- | --- | --- |
| 0 | Imported, or nothing to change | Nothing; check the version in `/actuator/info` on each instance within a minute |
| 1 | Refused: a validation problem, an unreviewed row, or an id the importer does not own. Nothing was written | Fix the files (problems are listed as `file:line: [id] rule`) and run again |
| 2 | Could not run: bad arguments, the data root is not a directory, the `e2e` profile outside prof-test, or the database failed | Check the path, the arguments and the database settings. The chain of exception classes and the SQL state are logged, never a message |

Logging at DEBUG (`--logging.level.za.co.screenwise=DEBUG`) shows full driver errors, which can quote lexicon rows. Do that only where the log is not shipped to the central pipeline, and keep the output local (`docs/standards/sensitive-content.md`). In production, `logServerErrorDetail=false` in the JDBC URL keeps server detail out of driver messages altogether.

## An empty lexicon

Readiness (`/actuator/health/readiness`) is DOWN while the served snapshot has no ACTIVE lexicon entries, so a new environment takes no traffic until data is imported (owner, 2026-09-25). It turns UP by itself once an import is loaded. A development database may set `screenwise.snapshot.allow-empty-lexicon=true` (`SCREENWISE_SNAPSHOT_ALLOW_EMPTY_LEXICON`) instead.

## prof-test

The `e2e` profile seeds `data/examples` at start-up through the same importer (actor `seed`); a restart over the same files records no version. `e2e/tests/api/import.spec.ts` runs the command as a one-off container: `docker compose -f docker-compose.test.yml run --rm --no-deps app --screenwise.import=/seed-v2`.

## A database seeded before T-031

Rows written by the old seed have no `import:` provenance, so the importer refuses to overwrite them. Reset prof-dev (`docker compose -p prof-dev -f docker-compose.yml down -v`) and import again.
