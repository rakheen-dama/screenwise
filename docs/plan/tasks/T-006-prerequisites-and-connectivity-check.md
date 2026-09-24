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
- [ ] Unit test for the health indicator: DOWN with the missing extension named when the query returns fewer rows than expected; UP otherwise.
- [ ] `./scripts/verify.sh` passes.

## Plan

## Follow-ups
