---
id: T-001
title: Prove the build, add the Maven wrapper, resolve versions, get CI green
phase: 0
status: in_progress
owner: agent
model: opus
depends_on: [H-001]
human_gate: false
design_refs: [docs/design/14-stack-deployment.md, docs/adr/0001-maven-two-module-layout.md]
---

## Goal

The scaffold was written without access to Maven Central and has never been built. Make it build, pin current versions, and get the first green CI run.

## How to run

Run this task in an interactive session: it may need to edit `.github/`, which asks for a human's approval.

## Scope

- Generate the Maven wrapper (`mvn -N wrapper:wrapper`) pinned to the latest Maven 3.9.x; commit `mvnw`, `mvnw.cmd`, `.mvn/wrapper/`.
- Move the Spring Boot parent to the latest stable 4.x release and JaCoCo to the latest release that supports Java 25. Check with `./mvnw versions:display-parent-updates versions:display-plugin-updates versions:display-property-updates`.
- Fix whatever stops `./scripts/verify.sh` passing on JDK 25 (starter names, plugin configuration, compiler warnings).
- Confirm the `build` job in `.github/workflows/ci.yml` runs green on the PR; update action versions if newer majors exist. The `e2e` job is expected to fail until T-014 and is not required yet.
- Update `README.md` and `CLAUDE.md` commands if anything changed.

## Out of scope

- Formatter, Error Prone, ArchUnit (T-002). Any production code.

## Acceptance criteria

- [ ] `./scripts/verify.sh` passes locally on JDK 25 using `./mvnw`.
- [ ] CI check `build` is green on the PR.
- [ ] Every version in the POMs is a current stable release; the VERSION NOTE comment in the parent POM is removed.
- [ ] `PROGRESS.md` records the versions chosen and anything surprising about Spring Boot 4.

## Plan

## Follow-ups
