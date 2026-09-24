---
id: T-002
title: "Quality tooling: formatter, static analysis, ArchUnit, warnings as errors, integration-test wiring"
phase: 0
status: in_progress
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
- Choose and add a property-based testing library; record the choice in `testing-strategy.md`.
- If a tool does not yet support Java 25, record it in the inbox with a fallback instead of downgrading Java.

## Acceptance criteria

- [ ] A deliberately mis-formatted file, a nullable dereference, a Spring import in core and a compiler warning each fail `./scripts/verify.sh` (show this in the PR, then remove the examples).
- [ ] `./scripts/verify.sh` passes and CI is green.
- [ ] Full gate runs in under 3 minutes on a laptop at this stage.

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
  - Each rule has a companion test that runs it against a small fixture in the test tree and asserts a violation, so the rules can fail.
- **Property-based testing: jqwik 1.10.1** (test scope, core). Its database file goes to `target/` via `junit-platform.properties`. First property: `Severity.isAtLeast` is a total order. Record the choice in `testing-strategy.md`.
- **Proof for criterion 1:** apply each deliberate breakage in turn, run `./scripts/verify.sh`, keep the failure line for the PR, revert.
- **Also in scope:** T-001 follow-up 4 (Surefire `failIfNoTests`, so a zero-test run cannot let `jacoco:check` skip in silence). T-001 follow-up 1 (`@SpringBootTest`) needs an ADR amendment, so it goes to the inbox.
- **Risks:** Error Prone or palantir on JDK 25 (needs `jdk.compiler` exports; if a tool fails, inbox with a fallback, never downgrade Java); jqwik against JUnit 6 platform; build time against the 3-minute budget.

## Follow-ups
