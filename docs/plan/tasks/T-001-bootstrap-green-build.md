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

- [x] `./scripts/verify.sh` passes locally on JDK 25 using `./mvnw`. Proven twice: in the working tree, and from a fresh `git clone` of this branch (`mvnw` mode 755, Maven 3.9.16 fetched by the wrapper).
- [x] CI check `build` is green on the PR. PR #7, run 36015539061: `build` passed in 48s — 3 tests, "All coverage checks have been met", `verify: OK`. The wrapper fetched Maven 3.9.16 on the Linux runner and its SHA-256 validated, or the job would have stopped there. `e2e` failed in 6s with "Some specified paths were not resolved, unable to cache dependencies", which is exactly the missing `e2e/package-lock.json` named in Follow-up 5; it is not required until T-014.
- [x] Every version in the POMs is a current stable release; the VERSION NOTE comment in the parent POM is removed. `versions:display-parent-updates`, `display-plugin-updates` and `display-property-updates` report nothing stale except `4.2.0-M2`, a milestone.
- [x] `PROGRESS.md` records the versions chosen and anything surprising about Spring Boot 4.

## Plan

Environment checked first: JDK 25.0.1 (Corretto), Maven 3.9.9, Maven Central reachable.

**Versions resolved against Central metadata (not guessed):**

| What | Was | Now | Why |
| --- | --- | --- | --- |
| Maven (wrapper) | none | 3.9.16 | latest 3.9.x; wrapper generated with `wrapper:3.3.4` |
| `spring-boot-starter-parent` | 4.0.0 | 4.1.1 | latest stable 4.x (4.2.0-M2 is a milestone, not stable) |
| `jacoco-maven-plugin` | 0.8.14 | 0.8.15 | latest release; 0.8.14+ supports Java 25 class files |

**Steps**

1. Generate the wrapper with `-Dtype=only-script` so no `maven-wrapper.jar` binary lands in the repository; the script fetches the pinned distribution, and `distributionSha256Sum` is pinned so a tampered download cannot be executed.
2. Bump the parent POM to Spring Boot 4.1.1 and JaCoCo 0.8.15; delete the VERSION NOTE comment.
3. Run `./scripts/verify.sh` and fix every real failure: starter artifact names under Boot 4, plugin configuration, `-Xlint:all` warnings on JDK 25. No check is skipped or weakened to get green.
4. Cross-check with `versions:display-parent-updates`, `display-plugin-updates`, `display-property-updates` that nothing else is stale.
5. Update `.github/workflows/ci.yml` action majors (Dependabot already flags checkout v7, setup-java v6, setup-node v7, upload-artifact v7); verify each tag exists before pinning.
6. Update `README.md` / `CLAUDE.md` command lines that say `mvn` where `./mvnw` now exists.
7. Gate, `code-reviewer`, PR, watch CI. The `e2e` job is expected to fail until T-014; only `build` must be green.

**No tests are added.** This task changes build configuration only; the existing `SeverityTest` is the thing that proves the toolchain compiles and runs tests. Acceptance is "`verify.sh` green locally and `build` green in CI", which is itself the evidence.

**Risks**

- Spring Boot 4.1 may rename starters again relative to the 4.0 scaffold (`spring-boot-starter-webmvc`). Resolution failure will say so plainly.
- `-Xlint:all` with `showWarnings` on JDK 25 can surface warnings from generated or Spring-annotated code; fix the code, do not silence the lint.
- JaCoCo needs to instrument Java 25 bytecode; if 0.8.15 cannot, that is a blocker for a human, not a reason to drop the coverage gate.
- `screenwise-app/src/test/.../ScreenwiseApplicationTests` is a `@SpringBootTest`, which the root `CLAUDE.md` and ADR 0007 forbid ("no Spring integration tests"). Scaffold contradiction; recorded under Follow-ups rather than silently deleted.

## Follow-ups

Proposed tasks; none of these is fixed here, and none blocks a green `build`.

1. **`ScreenwiseApplicationTests` is a `@SpringBootTest`, which the architecture forbids.** The root `CLAUDE.md` says "no Spring integration tests" and ADR 0007 puts everything that crosses a process boundary behind a Playwright spec. The scaffold nevertheless ships a `contextLoads()` test. It passes in about 2 seconds with no Docker, and right now it is the only thing proving the Spring context assembles under Boot 4.1.1, so deleting it inside a task called "prove the build" would remove evidence rather than add it. **T-002 owns the call**: either write the ArchUnit rule with a named, justified exemption for this one smoke test, or delete the test and let `e2e/`'s stack start-up be the proof. Deciding it here would pre-empt T-002 and needs an ADR amendment either way.
2. **Mockito self-attaches a Java agent at test time.** `spring-boot-starter-test` pulls in Mockito, which dynamically loads `byte-buddy-agent`; the JDK already warns that "dynamic loading of agents will be disallowed by default in a future release". Harmless on JDK 25, a build break on some later JDK. Fix is to declare Mockito as a `-javaagent` on Surefire's `argLine`, which has to compose with JaCoCo's `argLine` rather than overwrite it. Belongs with T-002's build hardening. Falls away entirely if follow-up 1 removes the only Spring test.
3. **`Dockerfile` still shells out to `mvn`, not `./mvnw`.** Fine inside the `maven:3.9-eclipse-temurin-25` base image, so the wrapper's pinned 3.9.16 is not what builds the image, and the two can drift. The file is marked a draft that T-014 proves; raise it there.
4. **`jacoco:check` skips silently when there is no execution data, so "green" can one day mean "no gate ran".** Reproducible today: `./mvnw -pl screenwise-core clean verify -Dtest=NoSuchTest -Dsurefire.failIfNoSpecifiedTests=false` prints "Skipping JaCoCo execution due to missing execution data file" and BUILD SUCCESS — zero tests run, no coverage enforced, exit 0. Nothing is being masked right now (the gate demonstrably fails on real under-coverage, and `screenwise-core` is at 100% line and branch), but a future Surefire or JUnit-platform test-discovery regression would go green with the coverage gate quietly switched off and no signal at all. Fix belongs with T-002's build hardening: `failIfNoTests=true` on Surefire, or an enforcer `requireFilesExist` on `target/jacoco.exec` before `jacoco:check`. Found by the `code-reviewer` run on this task.
5. **The CI `e2e` job cannot pass yet.** `actions/setup-node` is configured with `cache: npm` and `cache-dependency-path: e2e/package-lock.json`, and no lockfile is committed, so the job fails before it reaches Playwright. Expected until T-014, which should commit the lockfile.
6. **`docs/standards/security.md` says "Dependabot and CI scanning stay on", and CI scanning is not on.** Dependabot is configured; nothing scans the resolved dependency graph in `verify` or in the `build` job. That gap is why the Tomcat advisories above were found by a reviewer reading a dependency tree by hand rather than by a gate, on the one task whose job was to pin versions. Propose a task adding an advisory scan to the `build` job — `osv-scanner` or OWASP `dependency-check`; note `dependency-review-action` needs Advanced Security on a private repository. This is the first moment a real resolved graph exists, so it is the right moment to raise it. Raised by the `security-reviewer` run.
7. **`.github/workflows/claude-review.yml.disabled` needs hardening before anyone enables it.** Inert today (GitHub only reads `*.yml`/`*.yaml`) and untouched by this task. Whoever enables it: `anthropics/claude-code-action@v1` is a third-party **mutable tag running with `secrets.ANTHROPIC_API_KEY` in its environment** — that is the case where a tag hijack does leak a secret, so pin it to a SHA. `id-token: write` is not needed for the API-key path; drop it. Keep the `pull_request` trigger (fork PRs get no secret) and never move it to `pull_request_target`. And note the workflow feeds PR-authored content to an agent holding `pull-requests: write`, so prompt injection can produce attacker-influenced review comments.
8. **`_to_delete/` is tracked, and contains a second `.env.example`.** `_to_delete/_x_1790258575/` is a committed duplicate of the scaffold (from `45a71ab`), including stale copies of `README.md` and `CLAUDE.md` that still say "wrapper arrives with T-001". Values in the duplicate `.env.example` are empty or local-dev placeholders, so nothing is leaked today, but two env templates is two sources of truth and one of them is unwatched. Housekeeping: delete the directory.
