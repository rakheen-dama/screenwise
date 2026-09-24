---
id: T-002
title: "Quality tooling: formatter, static analysis, ArchUnit, warnings as errors, integration-test wiring"
phase: 0
status: done
owner: agent
model: opus
depends_on: [T-001]
human_gate: false
design_refs: [docs/standards/coding-standards.md, docs/standards/testing-strategy.md]
---

## Goal

Make the build refuse low-quality code, so reviews can focus on behaviour.

## Scope

- Spotless with a Java formatter that supports Java 25 (palantir-java-format or google-java-format); `spotless:check` bound to `verify`; document `./mvnw spotless:apply` in `CLAUDE.md`.
- Error Prone with NullAway in JSpecify mode, packages `za.co.screenwise`; add `org.jspecify:jspecify`; `@NullMarked` on every package via `package-info.java`.
- `-Werror` with the existing `-Xlint` set; fix or narrowly suppress with a reason.
- ArchUnit tests: core has no Spring, JDBC, servlet or HTTP client imports; app feature packages do not reach into each other's internals; no `System.out`, no `java.util.logging`.
- Choose and add a property-based testing library; record the choice in `testing-strategy.md`. (Superseded 2026-09-24: jqwik was removed on the owner's instruction; property tests are plain JUnit.)
- If a tool does not yet support Java 25, record it in the inbox with a fallback instead of downgrading Java.

## Acceptance criteria

- [x] A deliberately mis-formatted file, a nullable dereference, a Spring import in core and a compiler warning each fail `./scripts/verify.sh` (show this in the PR, then remove the examples). *The four failure lines are in the PR description. The permanent guard is `ArchitectureRulesTest` in each module, which proves the rules fail on fixtures.*
- [x] `./scripts/verify.sh` passes and CI is green. *CI `build` (the required check) is green on PR #8. `e2e` stays red until T-014 commits `e2e/package-lock.json` (T-001 follow-up 5); it is not yet required.*
- [x] Full gate runs in under 3 minutes on a laptop at this stage. *About 15 s from `clean`.*

## Plan

Versions checked against Central metadata on 2026-09-24, all properties in the parent POM (none are BOM-managed except where noted at build time).

- **Formatter.** Spotless Maven plugin 3.10.2 with palantir-java-format 2.99.0 (4-space, 120 columns, already the style of the existing code) plus `removeUnusedImports`. `check` bound in the parent to `verify`. `./mvnw spotless:apply` documented in the root `CLAUDE.md`.
- **Error Prone 2.50.0 + NullAway 0.14.1** in `maven-compiler-plugin` `annotationProcessorPaths`, `-XDcompilePolicy=simple --should-stop=ifError=FLOW -Xplugin:ErrorProne`, NullAway at ERROR with `AnnotatedPackages=za.co.screenwise` and `JSpecifyMode=true`. *(Changed while building: `.mvn/jvm.config` is protected from agent edits, so javac is forked and the `jdk.compiler` exports/opens are `-J` args on the compiler plugin. They sit next to the plugin that needs them, and each compile costs about a second more.)*
- **JSpecify 1.0.1**: `@NullMarked` `package-info.java` on every main package. In core it is `provided` scope: annotations only, nothing needs them at run time, so it is not a runtime dependency and needs no ADR (flagged in the PR for a human to confirm). The app gets it through Spring already.
- **`-Werror`**: `failOnWarning` on the compiler with the existing `-Xlint:all,-processing,-serial`; covers Error Prone warnings too.
- **ArchUnit 1.5.0** (test scope, both modules):
  - core: no dependency on Spring, JDBC (`java.sql`, `javax.sql`), servlet (`jakarta.servlet`, `javax.servlet`) or HTTP clients (`java.net.http`, Apache HttpClient, OkHttp).
  - app: a class in feature `app.<a>` may use from feature `app.<b>` only types in `<b>`'s root package that are not repositories, entities or mappers (by name or `@Repository`).
  - both: no `System.out`/`err`, no `java.util.logging`, every main package `@NullMarked`, and (ADR 0007 wiring, the "integration-test" part of the title) no `*IT` test classes and no Testcontainers.
  - Each rule that test-tree code can break has a companion test. It runs the rule against a small fixture and asserts a violation, so we know the rule can fail. The shared rules are fixture-tested in core. The `*IT` and Testcontainers predicates have no fixture.
- **Superseded 2026-09-24: jqwik removed on the owner's instruction; property tests are plain JUnit.** **Property-based testing: jqwik 1.10.1** (test scope, core). Its database file goes to `target/` via `junit-platform.properties`. First property: `Severity.isAtLeast` is a total order. Record the choice in `testing-strategy.md`.
- **Proof for criterion 1:** apply each deliberate breakage in turn, run `./scripts/verify.sh`, keep the failure line for the PR, revert.
- **Also in scope:** T-001 follow-up 4 (Surefire `failIfNoTests`, so a zero-test run cannot let `jacoco:check` skip in silence). T-001 follow-up 1 (`@SpringBootTest`) needs an ADR amendment, so it goes to the inbox.
- **Risks:** Error Prone or palantir on JDK 25 (needs `jdk.compiler` exports; if a tool fails, inbox with a fallback, never downgrade Java); jqwik against JUnit 6 platform; build time against the 3-minute budget. (The jqwik risk no longer applies: the library was removed on 2026-09-24.)

## Follow-ups

Proposed; none blocks this task.

1. **Done (owner chose A, 2026-09-24).** **`@SpringBootTest` decision** (inbox item from T-002). Once it is answered: amend ADR 0007, then add an ArchUnit ban on `@SpringBootTest` (with the one named exception if option B is chosen).
2. **Closed: not needed, the `@SpringBootTest` is gone.** **Mockito self-attach** (T-001 follow-up 2). Add `-javaagent` to Surefire's `argLine`, composed with JaCoCo's. Only needed if the `@SpringBootTest` stays.
3. **`scripts/verify.sh` header comment** still says "unit + integration tests". Agents may not edit `scripts/` without approval. Suggested text: "compile with -Werror, Error Prone and NullAway; unit, property and ArchUnit tests; coverage; Spotless. No integration tests here (ADR 0007)."
4. **`--strict-checksums` in `.mvn/maven.config`** (security-reviewer). Right now artefact checksum mismatches only warn. `.mvn/` is protected from agent edits, so a human makes this one-line change.
5. **Spotless warns about `sun.misc.Unsafe`** (`ModuleHelper`, spotless-lib 4.10.2) on JDK 25. The build is unaffected; the warning is noise until a Spotless release drops that call. Watch Dependabot bumps.
6. **Advisory scan in CI** (T-001 follow-up 6) should cover the build-time tools this task added: the Spotless formatter and the Error Prone and NullAway processor paths, which Dependabot may not track.
7. **File-I/O ban in core, for T-004** (CodeRabbit on PR #8). `screenwise-core/CLAUDE.md` forbids file I/O outside loader classes that take a `Reader` or `InputStream`, and no ArchUnit rule enforces this yet. When T-004 adds the loaders, it should add a rule banning `java.nio.file`, `java.io.File*` and similar outside those loader classes, plus a fixture test.
