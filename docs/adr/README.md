# Architecture decision records

One decision per file, numbered, never deleted. To change a decision, write a new ADR that supersedes the old one. Agents draft ADRs as `proposed` with `/adr`; a human accepts them by merging with the status changed to `accepted`.

| No. | Title | Status |
| --- | --- | --- |
| [0001](0001-maven-two-module-layout.md) | Maven build with a pure-Java core module and a Spring Boot app module | accepted |
| [0002](0002-signals-separate-from-verdicts.md) | Signals are separate from verdicts; policy profiles are versioned configuration | accepted |
| [0003](0003-in-process-first-call.md) | The first call runs entirely in-process against immutable snapshots | accepted |
| [0004](0004-admin-console-thymeleaf-htmx.md) | Admin console is server-rendered with Thymeleaf and HTMX | accepted |
| [0005](0005-deep-review-anthropic-spring-ai.md) | Deep review uses Anthropic models through Spring AI, behind a provider interface | accepted |
| [0006](0006-human-owned-sensitive-data.md) | Sensitive data is human-owned; agents build tooling only | accepted |
| [0007](0007-unit-tests-plus-e2e-stack.md) | Unit tests in Maven; integration coverage through the `prof-test` stack and Playwright | accepted |
| [0008](0008-walking-skeleton-first.md) | Build a walking skeleton before thickening any component | accepted |
| [0009](0009-icu4j-confusable-folding.md) | Confusable folding uses ICU4J skeletons per code point, not a hand-kept table | proposed |
| [0010](0010-api-authentication-jwt.md) | Client API authentication: locally validated JWTs | accepted |
| [0011](0011-decision-writer-durability.md) | Decision records: an in-memory queue with back-pressure, derived ids for idempotency | proposed |
