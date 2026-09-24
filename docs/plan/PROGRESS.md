# Progress log

Newest entry first. One entry per task session. Keep entries short and factual: what changed, decisions and why, traps, follow-ups.

## 2026-09-24: test strategy and skeleton restructure

- ADR 0007: unit tests in Maven, Playwright against the `prof-test` stack, no Testcontainers. ADR 0008: walking skeleton first.
- Phase 1 tasks renumbered: old T-010 to T-030 are now T-020 to T-040; new T-006 (prerequisites) and T-010 to T-015 (skeleton). Thickening tasks now depend on the skeleton and prove boundary behaviour with Playwright specs.
- Added `docker-compose.yml` (`prof-dev`), `docker-compose.test.yml` (`prof-test`), `db/init/01-extensions.sql`, `Dockerfile`, `application-e2e.yml`, `e2e/` Playwright project with `fixme` specs naming their tasks, `scripts/e2e.sh`, `scripts/doctor.sh`, CI `e2e` job.
- Draft status: none of it has run. T-006 and T-014 prove the stacks, image and suite.

## 2026-09-24: ProfanityBench candidates imported

- `scripts/import_profanitybench.py` converts the SA-related subset of ProfanityBench (MIT) into DRAFT lexicon candidates under `data/candidates/profanitybench/` (1,316 rows, 13 languages) plus 379 benign-vocabulary candidates. Nothing is ACTIVE; H-002 and H-004 review them.
- Known gaps in the source: no k-word or other apartheid-era racial slurs for SA, siSwati and isiNdebele thin, upstream data looks LLM-assisted with 10 conflicting severities.

## 2026-09-19: repository scaffolded

- Scaffold, Claude Code configuration, standards, ADRs 0001 to 0006 and the Phase 0 and 1 task files created from the design document.
- The Maven build has not been run yet: the scaffolding environment had no access to Maven Central. T-001 proves the build and resolves versions.
- Next: a human completes H-001 (Day 0 in `docs/guides/HUMAN-AI-PLAYBOOK.md`), then `/next-task T-001`.
