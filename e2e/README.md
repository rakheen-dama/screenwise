# Screenwise end-to-end tests

Playwright, TypeScript, run against the `prof-test` stack or any base URL. This is the project's integration test layer: there are no Testcontainers or Spring integration tests in the Maven build (ADR 0007).

```bash
./scripts/e2e.sh                          # full cycle: build image, start prof-test, test, tear down
./scripts/e2e.sh --grep @smoke            # just the smoke spec
KEEP_STACK=1 ./scripts/e2e.sh             # leave prof-test running to poke at (http://localhost:8081)
E2E_BASE_URL=http://localhost:8080 npx playwright test   # against the app running from your IDE on prof-dev (e2e profile needs SCREENWISE_STACK=prof-test and the key, below)
cd e2e && npx playwright test --ui        # interactive mode against a running stack
KEEP_STACK=1 ./scripts/e2e.sh --grep @smoke && node e2e/load/p99.mjs   # p99 of POST /v1/screen, 1,000 sequential (from T-012)
node e2e/load/p99.mjs --method GET --path /actuator/health/liveness     # any other endpoint
KEEP_STACK=1 ./scripts/e2e.sh --grep @smoke && node e2e/load/load.mjs  # the capacity profile, held to perf/thresholds.json (T-038)
```

API calls carry tokens from the stack's Keycloak (`http://localhost:8181`, realm from `keycloak/screenwise-realm.json`): `tests/global-setup.ts` fetches one per test client with client credentials before the run, and `requestToken(clientId, scopes)` in `tests/keycloak.ts` asks for others. An app started from the IDE with the `e2e` profile cannot reach `keycloak:8080`, so start prof-test's Keycloak (`docker compose -f docker-compose.test.yml up -d --wait keycloak`) and set `SCREENWISE_API_AUTH_JWK_SET_URI=http://localhost:8181/realms/screenwise/protocol/openid-connect/certs` for it.

`scripts/e2e.sh` always tears `prof-test` down (volumes included) unless `KEEP_STACK=1`, writes the app container log to `output/app.log`, and exits with Playwright's status. A full run (no Playwright arguments, on a stack it started) then adds three gates (T-038, T-039), in this order; each fails the run:

1. The capacity profile's burst: 50 requests a second for a minute. It fails on any failed request or on the API latency limits in `perf/thresholds.json`. The results land in `output/perf/api-burst.json`.
2. A Grype scan of the image. It fails on a critical advisory that has a fix.
3. The same image on `prof-staging` (`docker-compose.staging.yml`, profile `prod`, behind an nginx proxy on 8092), with `@smoke` and `@staging` run against it. The app log lands in `output/staging-app.log`.

`tests/api/staging.spec.ts` is skipped unless `E2E_PROXY_URL` is set. It is safe to rerun after an interrupted run. Dependencies are pinned by `package-lock.json`; `npm ci` reruns when it changes.

## Layout

| Path | Purpose |
| --- | --- |
| `tests/fixtures.ts` | Clients with Keycloak tokens (`CLIENTS.a`, `.b`, `.ops` for the actuator, `.limited` with a tiny rate limit), console users for the `e2e` profile, synthetic fixture texts, `screen()` helper, `sql()` to prove a row was persisted, `sqlWrite()` for state a spec cannot create through the API, `composeTest()` to disturb the stack on purpose (all three prof-test only) |
| `tests/api/*.spec.ts` | API contract through `request`; no browser |
| `tests/console/*.spec.ts` | Admin console flows in Chromium |
| `tests/keycloak.ts`, `tests/global-setup.ts` | Tokens from the stack's Keycloak |
| `load/p99.mjs` | Latency probe: sequential requests, p50/p95/p99/max; exits 1 on any non-2xx. Repeats one text, so it measures the result cache |
| `load/load.mjs` | Load test (T-038): the capacity profile at a fixed rate (open loop), distinct synthetic names, p50/p95/p99/max and errors per phase; exits 1 on a breach of `perf/thresholds.json`. `--phases burst` for one phase, `--quick` for 10 s phases. See `perf/README.md` |
| `output/` | Traces, screenshots, app container log from the last run (git-ignored) |

## Rules

- Specs use the synthetic tokens from `data/examples` and `fixtures.ts`. No real offensive terms, ever.
- A spec for a feature that does not exist yet is committed with `test.fixme(true, "T-0xx: ...")`, and the task that builds the feature removes the fixme. That keeps the suite green while showing the contract ahead of time.
- Specs that change state (lexicon add, queue actions) use unique synthetic terms so they can run in any order; `workers: 1` keeps them from interleaving. A spec that disturbs the stack (`@reload` restarts postgres) waits for readiness and one successful query before it ends, so the next spec finds a healthy stack.
- Console specs find elements by label, role or `data-testid`; never by CSS class.
- Every task that touches a request path, persistence, the console or the LLM tier adds or extends a spec here (definition of done).
