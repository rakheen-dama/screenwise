# 0007. Unit tests in Maven; integration coverage through a separate Compose test stack and Playwright

- Status: accepted
- Date: 2026-09-24
- Deciders: Rakheen (owner)

## Context

Testcontainers-based integration tests make the Maven build slow and heavy, which hurts the agents' inner loop and CI turnaround. The owner wants a fast unit-test build and a separate, realistic test environment.

## Options considered

1. **Testcontainers integration tests in `verify`.** Migrations, SQL and reload tested inside Maven; every build pays for Docker start-up; agents wait.
2. **Unit tests only in Maven; a named Compose test stack (`prof-test`) with the real app image, and a Playwright project that tests the API and the admin console against it.** Fast build; integration coverage moves to one realistic layer that also exercises the console and can target staging.
3. **No integration layer at all.** Unacceptable: migrations, tenant isolation and hot reload would be untested.

## Decision

Option 2. `./scripts/verify.sh` runs unit tests, coverage and static checks only; there are no `*IT` classes, no Testcontainers dependency and no Spring context tests (`@SpringBootTest`, Boot slice annotations, `SpringExtension`); ArchUnit enforces all three. That the Spring context assembles is proven by the `prof-test` stack starting; until T-014 makes the `e2e` job pass in CI, that proof is a local run of `./scripts/e2e.sh`, and a broken bean definition does not fail `verify` (amended 2026-09-24, owner's answer to the T-002 inbox item). `docker-compose.test.yml` (`prof-test`) starts Postgres and the app from the working tree with the `e2e` profile; `e2e/` is a Playwright TypeScript project; `./scripts/e2e.sh` runs the whole cycle. Postgres extensions are created by an `initdb` script and again by the first migration; nothing is installed by hand. Compose projects are named `prof-dev`, `prof-test` and `prof-staging` with matching container-name prefixes and distinct ports. `prof-staging` (`docker-compose.staging.yml`, added by T-039, 2026-09-30) runs the same image as a deployment does: profile `prod`, no `e2e` profile, credentials from the environment, data by the import command, behind a proxy. Only `@smoke` and `@staging` run against it, at the end of a full `./scripts/e2e.sh`, because the rest of the suite depends on the `e2e` profile's fixtures. CI runs `build` and `e2e` as separate jobs. Both are meant to be required on `main`: `build` once branch protection is on (open inbox item from T-001), `e2e` once T-014 makes it pass.

Anything that crosses a process boundary (migrations, SQL, `LISTEN/NOTIFY`, the async writer, authentication, the console, the LLM provider seam) is proven by a Playwright spec. Application-layer logic is unit-tested with the boundary behind an interface.

## Consequences

Builds stay under a few minutes. Database behaviour is tested through the API and console surface only, so repositories stay thin and a broken migration shows as a stack that fails to start (the e2e script uploads the app log). Playwright specs are written ahead of features with `test.fixme` naming the task, giving an executable contract. The suite doubles as a staging smoke test via `E2E_BASE_URL`.

## How we would know this was wrong

Bugs in SQL or tenant filtering escape to shadow mode that a Testcontainers test would have caught, or the e2e suite grows past 15 minutes and people stop running it.
