---
id: T-006
title: Prerequisites and connectivity check (doctor script, extension check, health indicator)
phase: 0
status: in_progress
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

- [ ] On a machine with the tools installed, `./scripts/doctor.sh` passes and exits 0; with Docker stopped it fails with a message naming Docker.
- [ ] Starting `prof-dev` from an empty volume yields both extensions without any manual step (shown by the doctor's query).
- [x] Unit test for the health indicator: DOWN with the missing extension named when the query returns fewer rows than expected; UP otherwise.
- [x] `./scripts/verify.sh` passes.

## Plan

- **Dependencies (app):** `spring-boot-starter-jdbc` and the `org.postgresql:postgresql` driver (runtime), both BOM-managed. Flyway and the `V…__extensions.sql` migration stay with T-011, which names that file in its scope; adding Flyway here would make the context test need a live database. `db/init/01-extensions.sql` is already mounted in both Compose files.
- **Datasource config:** no default URL in `application.yml`, so a deployment without `SPRING_DATASOURCE_URL` fails fast instead of pointing at localhost. `ScreenwiseApplicationTests` sets a URL as a test property; Hikari connects lazily, so the context still loads without a database.
- **Types (`za.co.screenwise.app.platform`):**
  - `ExtensionCatalog`: interface, `Set<String> installed(Collection<String> names)`.
  - `JdbcExtensionCatalog`: `JdbcClient`, `select extname from pg_extension where extname in (:names)`.
  - `DbExtensionsHealthIndicator` (bean `db-extensions`): implements `HealthIndicator`; UP with `extensions` detail when every required extension is present, DOWN with `missing` detail naming the absent ones; a query failure is DOWN with the fixed detail `error: query failed`, so driver messages (hosts, users) never reach a response (security review).
  - `management.endpoint.health.group.readiness.include: readinessState,db-extensions`.
- **Tests:** `DbExtensionsHealthIndicatorTest` with a fake catalog: all present → UP; one missing → DOWN naming it, not naming the present one; none present → DOWN naming both; catalog throws → DOWN. The context test proves the bean is wired and the readiness group resolves (Boot validates group membership at start-up).
- **e2e:** `smoke.spec.ts` readiness test also asserts `components["db-extensions"].status == "UP"`. The e2e job cannot run in CI until T-014 (no `package-lock.json`, draft Dockerfile), so it is proven by hand against `prof-test` with curl.
- **Doctor (NOT DONE: blocked, see HUMAN-INBOX).** `Edit(./scripts/**)` is on the project's permission "ask" list and approval was not available in the agent session, so `scripts/doctor.sh` is unchanged from `main`. Intended change: skip the Docker-dependent checks when the daemon is down, so the one failure names Docker. When `prof-dev` is not running, the doctor says so and starts it with `docker compose up --wait` (`--no-stack` skips), checks both extensions by query, and stops the stack again if it started it. Port checks work on macOS (`lsof`) and Linux (`ss`).
- **Docs:** `docs/runbook/prerequisites.md`.
- **Risks:** Boot 4 moved the health API (`org.springframework.boot.health.contributor`); the compiler will tell. Health contributor names with a hyphen must be accepted by Boot 4's name validation.

## Follow-ups

- **To finish this task:** the doctor change in the Plan above (start and stop `prof-dev`, `--no-stack`, `ss` fallback that reports "not checked" rather than "free", skip Docker-dependent checks when the daemon is down, drop the `T-006 completes this` line), then extend the runbook's port row with `ss`. Then prove AC 1 and 2 by running the doctor on a machine with Node 22+.
- The smoke spec's `db-extensions` assertions are proven by hand only (curl against `prof-test`, same response shape) until T-014 makes `./scripts/e2e.sh` and the CI `e2e` job run. A green `build` job is not e2e coverage.
- Proposed (for T-036 or a small task): every `/actuator/health/readiness` call now queries `pg_extension` and the endpoint is unauthenticated. Put actuator on a management port or set `management.endpoint.health.cache.time-to-live` to a few seconds (security review, low).
- Still open from T-001: `ScreenwiseApplicationTests` is a `@SpringBootTest`, which ADR 0007 rules out. This task added a readiness-group assertion to it rather than resolving that.
