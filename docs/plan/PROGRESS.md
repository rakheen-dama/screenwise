# Progress log

Newest entry first. One entry per task session. Keep entries short and factual: what changed, decisions and why, traps, follow-ups.

## 2026-09-24: T-003 taxonomy and core value types

- `taxonomy`: `Category` (12) and `TargetGroup` (9), in design-table order; `Category.requiresTargetGroup()` is the single source for the HATE_SPEECH rule.
- `engine`: `Signal`, `SignalSource`, `EvidenceRef`, `Verdict`, `ReasonCode`, `Versions`, `TextType`, `ScreeningRequest`, `ScreeningResult`. All records or enums, JDK only, validated in compact constructors; messages name the field, never the text.
- Decisions: `Optional` record components for genuinely absent values (the coding standard now says so); `ScreeningRequest.policyProfile` uses the API's field name; `toString` redacts the text (code-point count only); reason codes are one per policy rule, stored once each in rule order, and documented in `09-policy-profiles.md`; BLOCK and REVIEW must carry a reason code; `Versions` needs lexicon and policy of at least 1.
- Benign coverage is deliberately not a `SignalSource`: it has no category. T-010 adds it to `ScreeningResult`.
- `JdkOnlyDependenciesTest` is a source-scan stopgap for "core is JDK only" until T-002's ArchUnit rule exists; delete it then.
- Trap: another `/next-task T-003` process ran on the same working tree at the same time and committed review fixes mid-session. When several sessions share a checkout, use a git worktree per task.
- Follow-ups for T-010, T-011, T-012/T-033 and T-025 are listed in the task file.

## 2026-09-24: T-001 first green build

- The build had never run. It now does: `./scripts/verify.sh` is green on JDK 25.0.1 from a clean clone, using `./mvnw`.
- Versions resolved against Central metadata, not guessed. Maven wrapper 3.9.16 (`wrapper:3.3.4`); `spring-boot-starter-parent` 4.0.0 -> **4.1.1**, the latest stable 4.x (4.2.0-M2 exists but is a milestone); `jacoco-maven-plugin` 0.8.14 -> **0.8.15**. `versions:display-parent-updates`, `display-plugin-updates` and `display-property-updates` now report nothing stale apart from that milestone.
- Wrapper generated with `-Dtype=only-script`, so no `maven-wrapper.jar` binary is committed; `mvnw` fetches the pinned distribution from Central. `mvnw` is committed mode 755 and `.gitattributes` already forces LF on it and CRLF on `mvnw.cmd`.
- Because that download *is* executed, `distributionSha256Sum` is pinned in `maven-wrapper.properties`. Central publishes only a `.sha512` for `apache-maven-3.9.16-bin.zip`, so the SHA-256 was derived from a download first verified against that `.sha512`. Proven both ways: a wrong sum stops the wrapper with "Failed to validate Maven distribution SHA-256" and exit 1; the real sum validates a fresh download. **Change `distributionUrl` and you must change this sum the same way, or the build stops.**
- GitHub Actions majors bumped, each tag confirmed against the API, then **pinned to commit SHAs** rather than mutable tags, with `persist-credentials: false` on both `checkout` steps because both jobs run PR-authored code: checkout v7.0.1, setup-java v6.0.1, setup-node v7.0.0, upload-artifact v7.0.1.
- **Spring Boot 4.1.1 pins Tomcat 11.0.24, which has three critical advisories** — CVE-2026-65905 (DIGEST replay, CVSS 9.8), CVE-2026-65182 and CVE-2026-68525 (both authorisation bypasses), all fixed in 11.0.25. Overridden to `tomcat.version` 11.0.26, the current patch. Nothing is reachable today (no realm, authenticator or security constraint exists), but this task sets the baseline and T-012/T-013/T-036 add exactly the authenticated API and console where those bypasses bite. The POM comment naming the removal condition is load-bearing: delete the override only once Boot's managed `tomcat.version` is **at or above the version pinned there**, never merely at the version that fixed the CVEs, or the deletion downgrades Tomcat. Nothing watches the property automatically, which is the argument for the CI advisory scan proposed as a follow-up. Found by the `security-reviewer` run, confirmed against OSV; a sweep of all 86 resolved compile and test artefacts now returns zero advisories. Proven at runtime, not just in the dependency graph: the repackaged jar logs `Starting Servlet engine: [Apache Tomcat/11.0.26]` and `/actuator/health` returns `UP`. Worth doing, because `ScreenwiseApplicationTests` uses a `MOCK` web environment and never starts Tomcat — the unit gate alone could not have caught a Tomcat that failed to start.
- **Nothing about Spring Boot 4 broke.** The scaffold's guesses were already right: `spring-boot-starter-webmvc` (Boot 4's rename of `spring-boot-starter-web`) resolves, and the 4.0.0 -> 4.1.1 move needed no source or configuration change. No compiler warnings under `-Xlint:all` with `showWarnings`.
- Coverage gates are live and met: `screenwise-core` is 100% line and branch on its one class, and `jacoco:check` reports "All coverage checks have been met" rather than skipping. `screenwise-app` still has `jacoco.check.skip=true` (flips in T-033), and its only class is excluded from the bundle by the `**/*Application.class` exclude, so its report reads "0 classes" — expected, not a gate failure.
- Two things left alone deliberately and written up as follow-ups on the task: `ScreenwiseApplicationTests` is a `@SpringBootTest`, which the root `CLAUDE.md` and ADR 0007 forbid; and it drags in Mockito's dynamic self-attach, which the JDK warns will stop working. `Dockerfile` still says `mvn` and is T-014's to prove.
- The CI `e2e` job still fails (no `e2e/package-lock.json` for `setup-node`'s cache). Expected until T-014; only `build` is required.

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
