---
id: T-006
title: Prerequisites and connectivity check (doctor script, extension check, health indicator)
phase: 0
status: done
owner: agent
model: opus
depends_on: [T-001]
human_gate: false
design_refs: [docs/design/14-stack-deployment.md, docs/adr/0007-unit-tests-plus-e2e-stack.md]
---

## Goal

Nobody installs anything by hand. One command tells a developer or an agent whether the machine can run the dev and test stacks, and the app itself refuses to start against a database that lacks the extensions it needs.

## Scope

- `scripts/doctor.sh` (draft exists): checks Java 25, Maven, Docker with Compose v2, Node 22 or later, free ports for `prof-dev` (5432) and `prof-test` (5433, 8081), and that `docker compose -p prof-dev up --wait` brings Postgres up with `pg_trgm` and `vector` present. Clear pass/fail lines, exit code, no fixes applied silently.
- Postgres extensions are created by `db/init/01-extensions.sql`, mounted into the image's `initdb` directory in both Compose files, and again by the first Flyway migration with `CREATE EXTENSION IF NOT EXISTS`, so a database created outside Compose is also handled.
- A Spring `HealthIndicator` (`db-extensions`) that reports DOWN, naming the missing extension, when `pg_trgm` or `vector` is absent; readiness includes it.
- `docs/runbook/prerequisites.md`: what the doctor checks, what each failure means and how to fix it.

## Acceptance criteria

- [x] On a machine with the tools installed, `./scripts/doctor.sh` passes and exits 0; with Docker stopped it fails with a message naming Docker.
- [x] Starting `prof-dev` from an empty volume yields both extensions without any manual step (shown by the doctor's query). Evidence: a fresh `prof-dev` volume by hand on 2026-09-24, then the doctor's query; on 2026-09-25 the doctor's start-check-stop path against the existing volume, and `prof-test` (tmpfs data, same init mount, health check requires both extensions) from empty.
- [x] Unit test for the health indicator: DOWN with the missing extension named when the query returns fewer rows than expected; UP otherwise.
- [x] `./scripts/verify.sh` passes.

## Plan

- **Dependencies (app):** `spring-boot-starter-jdbc` and the `org.postgresql:postgresql` driver (runtime), both BOM-managed. Flyway and the `V…__extensions.sql` migration stay with T-011, which names that file in its scope. `db/init/01-extensions.sql` is already mounted in both Compose files.
- **Datasource config:** no default URL in `application.yml`, so a deployment without `SPRING_DATASOURCE_URL` fails fast instead of pointing at localhost.
- **Types (`za.co.screenwise.app.platform`):**
  - `ExtensionCatalog`: interface, `Set<String> installed(Collection<String> names)`.
  - `JdbcExtensionCatalog`: `JdbcClient`, `select extname from pg_extension where extname in (:names)`.
  - `DbExtensionsHealthIndicator` (bean `db-extensions`): implements `HealthIndicator`; UP with `extensions` detail when every required extension is present, DOWN with `missing` detail naming the absent ones; a query failure is DOWN with the fixed detail `error: query failed`, so driver messages (hosts, users) never reach a response (security review).
  - `management.endpoint.health.group.readiness.include: readinessState,db-extensions`.
- **Tests:** `DbExtensionsHealthIndicatorTest` with a fake catalog: all present → UP; one missing → DOWN naming it, not naming the present one; none present → DOWN naming both; catalog throws → DOWN. Boot validates readiness-group membership at start-up, so the `prof-test` stack starting proves the wiring (the `@SpringBootTest` that first did this was deleted on `main` by the owner's T-002 answer, and merging `main` removed it here too).
- **e2e:** `smoke.spec.ts` readiness test also asserts `components["db-extensions"].status == "UP"`. The e2e job cannot run in CI until T-014 (no `package-lock.json`, draft Dockerfile), so it is proven by hand: `prof-test` built from this branch and the smoke spec run against it from a scratch copy of `e2e/` with Node 24 (1 passed, 1 fixme skipped).
- **Doctor:** skip the Docker-dependent checks when the daemon is down, so the one failure names Docker (a busy port is then "owner unknown", not blamed on something else). When `prof-dev` is not running, the doctor says so, starts it with `docker compose up --wait`, checks both extensions by query, and removes its containers again, keeping the volume (`--no-stack` skips). Port checks use `ss` (Linux; a non-root `lsof` there cannot see other users' listeners) or `lsof` (macOS), and report "not checked" when neither exists. Compose calls are pinned to `-p prof-dev -f docker-compose.yml`, and Ctrl-C while starting removes the containers. A failed extension query is its own failure, not "missing extensions" with a volume-reset hint, and every Compose command the doctor prints is pinned to `prof-dev` too (CodeRabbit). Unknown arguments exit 2 with usage. (First blocked on an `Edit(./scripts/**)` approval; the owner resumed the task interactively on 2026-09-25.)
- **Docs:** `docs/runbook/prerequisites.md`.
- **Risks:** Boot 4 moved the health API (`org.springframework.boot.health.contributor`); the compiler will tell. Health contributor names with a hyphen must be accepted by Boot 4's name validation.

## Follow-ups

- The smoke spec's `db-extensions` assertions run only by hand until T-014 makes `./scripts/e2e.sh` and the CI `e2e` job work. A green `build` job is not e2e coverage.
- Proposed (for T-036 or a small task): every `/actuator/health/readiness` call now queries `pg_extension` and the endpoint is unauthenticated. Put actuator on a management port or set `management.endpoint.health.cache.time-to-live` to a few seconds (security review, low).
- T-011: the `application.yml` comment saying wrong credentials show as readiness DOWN stops being true once Flyway runs at start-up; update it there.
- This machine's nvm default is Node 20; Node 24 is installed. `nvm alias default 24` makes the doctor pass without a PATH override (owner's machine; not changed by the agent).
