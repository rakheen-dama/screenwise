# 0001. Maven build with a pure-Java core module and a Spring Boot app module

- Status: accepted
- Date: 2026-09-19
- Deciders: Rakheen (owner), Claude (design)

## Context

The team uses Maven, Java 25 and Spring Boot 4. The screening engine must be deterministic, fast and testable in isolation. Agents move faster in a simple build, but need hard boundaries they cannot erode by accident.

## Options considered

1. **Single module.** Fastest to start; nothing stops Spring, JDBC or HTTP leaking into engine code.
2. **Two modules: `screenwise-core` and `screenwise-app`.** The compiler enforces engine purity; one extra POM.
3. **Many modules (api, persistence, ml, llm, admin).** Strong boundaries everywhere; slow builds and a lot of wiring for a small team.

## Decision

Two Maven modules under group `za.co.screenwise`. `screenwise-core` has no Spring and no I/O. `screenwise-app` holds everything else, packaged by feature, with ArchUnit tests guarding feature boundaries. Build with the Maven wrapper; versions come from the Spring Boot BOM or parent POM properties.

## Consequences

Engine tests run in seconds without a Spring context. Feature boundaries inside the app rely on ArchUnit and review, not the compiler. Splitting the app later stays possible because features only meet through application services.

## How we would know this was wrong

App build or test times pass ten minutes, or ArchUnit violations become a recurring review finding.
