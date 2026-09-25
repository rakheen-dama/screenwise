# Coding standards

Java 25, Spring Boot 4, Maven. The goal is code a new engineer can read in one pass and an agent can change safely.

## Language and style

- Use records for values, sealed interfaces for closed sets, pattern matching over `instanceof` chains, `var` only where the type is obvious from the right-hand side.
- Immutable by default. Collections returned from public methods are unmodifiable. No public mutable fields, no setters on domain types.
- Null is not a value. Public APIs never return or accept null; use `Optional` for return values only. Every package has a `package-info.java` marked `@NullMarked` (an ArchUnit rule checks), NullAway enforces it at compile time, and the rare nullable spot says `@Nullable` from JSpecify. One exception: a record component may be `Optional` when the value is genuinely absent sometimes, because its accessor is a return value; give the record a convenience constructor that omits it.
- No Lombok, no reflection tricks, no static mutable state, no singletons outside Spring's container.
- Case conversion always uses `Locale.ROOT`. Text handling is by code point, never by `char`, unless a comment explains why it is safe.
- Exceptions: throw specific unchecked exceptions with messages that name the offending value's kind, never the screened text itself.
- Formatting is whatever palantir-java-format produces through Spotless: run `./mvnw spotless:apply`. Do not hand-format or argue with it.
- The compiler runs with `-Werror`, Error Prone and NullAway. Fix a warning rather than suppress it; where suppression is right, use the narrowest `@SuppressWarnings` with a comment saying why.
- Names say what a thing is in the domain language of `docs/design/`: `Signal`, `Verdict`, `PolicyProfile`, `EngineSnapshot`, `LexiconEntry`. Do not invent synonyms.

## Structure

- `screenwise-core`: packages by capability (`taxonomy`, `normalise`, `match`, `vocab`, `policy`, `engine`). Public surface is small and documented; the rest is package-private.
- `screenwise-app`: packages by feature. A feature exposes an application service and DTOs; repositories, entities and mappers stay package-private.
- Dependencies point inward: `app` depends on `core`; `core` depends on nothing of ours. Feature packages talk through application services, never through each other's repositories.
- Configuration is typed (`@ConfigurationProperties` records), validated at start-up, and documented in `application.yml` with safe defaults.

## Performance on the hot path

- Budget: p99 under 50 ms for the whole first call, a few milliseconds for the engine. See `docs/design/14-stack-deployment.md`.
- No regex compilation, no `String.format`, no stream pipelines and no boxing inside per-character or per-token loops.
- Build lookup structures once per snapshot; screening only reads them.
- Any change to normalisation, matching or policy evaluation runs the benchmark from T-038 once it exists, and the PR states the before and after.

## Persistence

- Flyway migrations only, forward only, one concern per migration, named `V<yyyyMMddHHmm>__<what>.sql`.
- SQL is explicit through `JdbcClient`, behind repository interfaces so services are unit-tested with fakes. No JPA.
- Every query on tenant data filters by `client_id`. A unit test proves the id is passed; a Playwright spec proves isolation end to end.
- The first migration creates the extensions with `IF NOT EXISTS`; the Compose stacks create them at first start. Nobody installs an extension by hand.

## Dependencies

- Prefer the JDK, then what the Spring Boot BOM already manages, then a well-maintained library with a compatible licence.
- Every new runtime dependency is justified in the PR description. In `screenwise-core` it needs an ADR.
- Versions live in parent POM properties, never inline in a module.

## Commits and PRs

- Conventional Commits with the task id: `feat(core): collapse repeated characters [T-020]`.
- One task per PR. Keep PRs under roughly 600 changed lines where you can; split the task if not.
- The PR description follows the template and says how each acceptance criterion was proven.
