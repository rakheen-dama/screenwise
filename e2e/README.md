# Screenwise end-to-end tests

Playwright, TypeScript, run against the `prof-test` stack or any base URL. This is the project's integration test layer: there are no Testcontainers or Spring integration tests in the Maven build (ADR 0007).

```bash
./scripts/e2e.sh                          # full cycle: build image, start prof-test, test, tear down
./scripts/e2e.sh --grep @smoke            # just the smoke spec
KEEP_STACK=1 ./scripts/e2e.sh             # leave prof-test running to poke at (http://localhost:8081)
E2E_BASE_URL=http://localhost:8080 npx playwright test   # against the app running from your IDE on prof-dev
cd e2e && npx playwright test --ui        # interactive mode against a running stack
```

## Layout

| Path | Purpose |
| --- | --- |
| `tests/fixtures.ts` | Credentials for the `e2e` profile, synthetic fixture texts, `screen()` helper |
| `tests/api/*.spec.ts` | API contract through `request`; no browser |
| `tests/console/*.spec.ts` | Admin console flows in Chromium |
| `output/` | Traces, screenshots, app container log from the last run (git-ignored) |

## Rules

- Specs use the synthetic tokens from `data/examples` and `fixtures.ts`. No real offensive terms, ever.
- A spec for a feature that does not exist yet is committed with `test.fixme(true, "T-0xx: ...")`, and the task that builds the feature removes the fixme. That keeps the suite green while showing the contract ahead of time.
- Specs that change state (lexicon add, queue actions) use unique synthetic terms so they can run in any order; `workers: 1` keeps them from interleaving.
- Console specs find elements by label, role or `data-testid`; never by CSS class.
- Every task that touches a request path, persistence, the console or the LLM tier adds or extends a spec here (definition of done).
