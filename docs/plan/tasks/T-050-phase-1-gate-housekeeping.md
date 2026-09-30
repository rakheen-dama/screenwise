---
id: T-050
title: Phase 1 gate housekeeping: design-doc drift, build guards, dependency check
phase: 1
status: todo
owner: agent
model: opus
depends_on: [T-040]
human_gate: false
design_refs: [docs/plan/gates/phase-1-gate.md, docs/standards/definition-of-done.md]
---

## Goal

Close the documentation drift and the two small enforcement gaps the Phase 1 gate found (sections 3.4 and 3.5), so the design docs, standards and module `CLAUDE.md` files describe the code again and a build cannot be weakened with a `-D` flag.

## Scope

- **Docs drift**, each against the code as it is:
  - `docs/standards/security.md:5-6`: the console uses form login with the roles `reviewer`, `approver` and `lexicon_editor` until Phase 2 brings OIDC (name the Phase 2 work); cross-tenant isolation is proven by Playwright (`security.spec.ts`, `screen.spec.ts`) and unit tests, not "integration tests" (ADR 0007).
  - `docs/design/13-privacy-security.md:8`: retention is 24 months, decided 2026-09-26 (`docs/runbook/configuration.md`, `docs/api/shadow-mode.md`), not "proposed 12 months".
  - `docs/design/README.md` "Decisions made since": add ADRs 0009, 0010 and 0011 and the `prof-staging` Compose project.
  - `screenwise-core/CLAUDE.md:11`: place the `data` and `taxonomy` packages in the dependency statement.
  - `docs/design/08-restricted-names.md:14`: the match rules are `EXACT`, `CONTAINS_WORD` (whole word) and `CONTAINS_WITH_QUALIFIER`.
  - `e2e/README.md:20,35`: `perf/thresholds.json` and `perf/README.md` are at the repository root (line 35 sits in a table of `e2e/`-relative paths).
  - `docs/adr/0009-icu4j-confusable-folding.md` and `docs/adr/README.md`: set `accepted` only if the owner said so in the gate PR (decision 5); otherwise leave it and say so in the PR.
- **Build guards.** Extend the `maven-enforcer-plugin` `requireProperty` block in `pom.xml` so `jacoco.check.skip` and `spotless.check.skip` must be `false` (or unset), the way `errorprone.extraArgs` is already pinned; show once in the PR that `./mvnw verify -Djacoco.check.skip=true` fails.
- **Suppression comment.** `screenwise-app/src/test/java/za/co/screenwise/app/lexicon/JdbcLexiconEditStoreTest.java:87`: add the reason its sibling at line 53 has.
- **Dependency check.** Run `./scripts/e2e.sh --grep @smoke` locally if Docker allows, or read the latest CI `e2e` job's scan output: if jackson-databind is still reported High (GHSA-q4xh-88c3-wmh7) and Dependabot has not bumped the Spring group, override the managed version property in `pom.xml` to the fixed release and explain it in the PR's "New dependencies".

## Out of scope

- `.github/workflows/ci.yml` (the stale "meant to be required" comment) and any new workflow: human-edited files. List them in the PR body for the owner.
- Any change to what the code does.

## Acceptance criteria

- [ ] Each drift row in the gate report's section 3.5 that names a file this task may edit is fixed, and `grep` for the old wording finds nothing.
- [ ] `./mvnw -q validate -Djacoco.check.skip=true` fails on the enforcer (the rules run in the `enforce-toolchain` execution bound to `validate`), and so does `-Dspotless.check.skip=true`; the default build passes.
- [ ] No `@SuppressWarnings` in either module lacks a reason comment (checked by grep in the PR).
- [ ] The PR states the jackson-databind finding's state with the CI run id it was read from.
- [ ] `./scripts/verify.sh` passes.

## Plan

(The implementing agent writes this before coding.)

## Follow-ups

(Proposed new tasks discovered while working.)
