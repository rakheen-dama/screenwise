# screenwise-app rules

- Package by feature under `za.co.screenwise.app`: `screening`, `decision`, `lexicon`, `policy`, `deepreview`, `admin`, `security`, `platform`. A feature package exposes a small public API; everything else is package-private. `AppArchitectureTest` enforces it: another feature may use only a feature's root-package types that are not repositories, entities or mappers; its sub-packages are internal.
- Controllers are thin: validate, call one application service, map the result. No business rules in controllers, entities or templates.
- The screening hot path never touches the database or the network. It reads an in-memory engine snapshot and hands persistence to the async writer.
- Database changes only through Flyway migrations in `src/main/resources/db/migration`, forward only, `CREATE EXTENSION IF NOT EXISTS` in the first one. Never edit a merged migration; add a new one.
- Repositories are thin, explicit SQL through `JdbcClient` (`NamedParameterJdbcTemplate` for batch inserts, which `JdbcClient` cannot do), behind interfaces so application services are unit-tested with fakes. There are no Spring integration tests and no Testcontainers here: anything that needs a real database is proven by a Playwright spec in `e2e/` against `prof-test` (ADR 0007).
- Every tenant query takes `client_id` as a parameter; a unit test proves it is passed.
- Errors use RFC 9457 problem details. Never echo the screened text or matched terms in an API response or an INFO-level log line; wrap screened text in `Redacted`.
- Admin console: Thymeleaf templates plus HTMX fragments, vendored under `static/vendor/`; no JavaScript build. Anything a Playwright spec needs carries a `data-testid`.
- The `e2e` profile (`application-e2e.yml`) is test-only: fake provider, static credentials, seed path. It must never be active by default, and `TestProfileGuard` stops start-up unless `SCREENWISE_STACK=prof-test` (set only by `docker-compose.test.yml`) and `e2e` is the only profile.
