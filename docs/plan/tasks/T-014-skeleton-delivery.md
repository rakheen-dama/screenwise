---
id: T-014
title: "Skeleton 5 of 6: container image, prof-test stack, Playwright project and CI e2e job"
phase: 1
status: review
owner: agent
model: opus
depends_on: [T-006, T-011]
human_gate: true
design_refs: [docs/design/14-stack-deployment.md, docs/adr/0007-unit-tests-plus-e2e-stack.md]
---

## How to run

Interactive session: this task edits `.github/`, `scripts/` and `e2e/`, which ask for approval.

## Scope

- Make the draft `Dockerfile` build a working image (multi-stage, Maven cache layer, non-root, JRE 25, `SIGTERM` graceful shutdown). Fix base image tags to what exists.
- Make `docker-compose.test.yml` (`prof-test`) start Postgres and the app with the `e2e` profile, seeded from `data/examples`, health-gated with `--wait`. No manual steps.
- Make the draft `e2e/` Playwright project run: install, config, the smoke spec, the API and console specs written in T-012 and T-013, HTML report, traces on failure.
- `scripts/e2e.sh`: build image, up, run, collect the app container logs into `e2e/output/`, down with volumes, exit with Playwright's status. Idempotent when a previous run was interrupted.
- CI: `e2e` job in `.github/workflows/ci.yml` running the script, required on `main`.
- One measured number: p99 of `/v1/screen` over 1,000 requests against `prof-test` from a small script, recorded in `PROGRESS.md`. The real benchmark is T-038.

## Acceptance criteria

- [x] `./scripts/e2e.sh` passes on a clean machine that passes `./scripts/doctor.sh`, in under 10 minutes. (2026-09-25: doctor 11/11; cold run 1m38s, warm about 16 s; CI job 2m56s.)
- [x] Both stacks can run at the same time (different ports and project names) and `docker ps` shows every container prefixed `prof-dev-` or `prof-test-`. (`docker ps` during a run: `prof-test-app`, `prof-test-postgres`, `prof-dev-postgres`.)
- [x] CI `build` and `e2e` are both green on the PR. (PR #20.)
- [ ] A human has run the e2e script locally and watched the console specs in headed mode (this is the gate).

## Plan

Most of the delivery is already drafted (Dockerfile, `docker-compose.test.yml`, `scripts/e2e.sh`, the CI `e2e` job, the Playwright project). This task proves each piece and fills the gaps.

- `e2e/package-lock.json`: commit it. CI's `setup-node` cache and `npm ci` both need it; its absence is why the `e2e` job fails on every run today.
- Dockerfile: check the base tags exist, the Maven cache layer works (no `|| true` hiding a real failure), the process runs non-root as PID 1 so SIGTERM reaches the JVM, and `server.shutdown: graceful` drains.
- `scripts/e2e.sh`: run it end to end from a clean state and after an interrupted run; always `npm ci` when the lockfile changed; exit with Playwright's status; the app log lands in `e2e/output/`.
- Both stacks at once: `prof-dev` and `prof-test` up together, `docker ps` shows only `prof-dev-*`/`prof-test-*` names.
- p99: `/v1/screen` does not exist until T-012. Write `e2e/load/p99.mjs` (plain Node `fetch`, no dependencies, sequential requests after a warm-up, configurable path, method and body), prove it against `prof-test` on a cheap endpoint, record that number clearly labelled as such, and leave the `/v1/screen` measurement as a follow-up for T-012.
- CI: the job already exists; make it pass. Making it a *required* check is a branch-protection setting, which the open inbox item (T-001) leaves to a human.
- Human gate: the owner runs `./scripts/e2e.sh` locally and watches the console project headed (its specs are `fixme` until T-013).

Risks: build time of the image in CI (no Maven cache across runs: BuildKit cache mounts are local only); Playwright browser download time; `--with-deps` needs sudo (fine on GitHub runners).

## Follow-ups

- Human: make `build` and `e2e` required checks on `main` (branch protection; the open T-001 inbox item).
- Human: `docker-compose.yml` now binds prof-dev Postgres to `127.0.0.1`; a running prof-dev picks that up after `docker compose up -d` recreates the container (data volume kept).
- T-012: record the `POST /v1/screen` p99 with `e2e/load/p99.mjs` (added to its scope).
- If the CI `e2e` job grows slow: cache the image build across runs (`docker buildx` with the GitHub Actions cache). Each run resolves Maven dependencies from scratch today (about 50 s of the 2m56s).
