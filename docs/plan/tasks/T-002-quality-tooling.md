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

## Follow-ups
