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
```

API calls carry JWTs from a test issuer whose RSA key pair `e2e/scripts/keygen.mjs` makes for each run into `e2e/.jwt/` (git-ignored, kept out of the Docker context and the CI artefacts); the stack reads the public half and `e2e/scripts/jwt.mjs` signs with the private half (`mintToken(clientId, scopes, claims)`). To start prof-test by hand, run `node e2e/scripts/keygen.mjs --keep` first, or the app does not start. An app started from the IDE with the `e2e` profile has no Compose mount, so run keygen and set `SCREENWISE_API_AUTH_PUBLIC_KEY_LOCATION=file:<repo>/e2e/.jwt/public.pem` for it. If compose ran without it, Docker made `e2e/.jwt/public.pem` a root-owned directory: `rm -rf e2e/.jwt` (with `sudo` if needed) and run keygen again.

`scripts/e2e.sh` always tears `prof-test` down (volumes included) unless `KEEP_STACK=1`, writes the app container log to `output/app.log`, and exits with Playwright's status. It is safe to rerun after an interrupted run. Dependencies are pinned by `package-lock.json`; `npm ci` reruns when it changes.

## Layout

| Path | Purpose |
| --- | --- |
| `tests/fixtures.ts` | Clients with minted tokens (`CLIENTS.a`, `.b`, `.ops` for the actuator, `.limited` with a tiny rate limit), console users for the `e2e` profile, synthetic fixture texts, `screen()` helper, `sql()` to prove a row was persisted, `sqlWrite()` for state a spec cannot create through the API, `composeTest()` to disturb the stack on purpose (all three prof-test only) |
| `tests/api/*.spec.ts` | API contract through `request`; no browser |
| `tests/console/*.spec.ts` | Admin console flows in Chromium |
| `scripts/keygen.mjs`, `scripts/jwt.mjs` | The run's test key pair, and minting tokens with it |
| `load/p99.mjs` | Latency probe: sequential requests, p50/p95/p99/max; exits 1 on any non-2xx. Not the benchmark (T-038) |
| `output/` | Traces, screenshots, app container log from the last run (git-ignored) |

## Rules

- Specs use the synthetic tokens from `data/examples` and `fixtures.ts`. No real offensive terms, ever.
- A spec for a feature that does not exist yet is committed with `test.fixme(true, "T-0xx: ...")`, and the task that builds the feature removes the fixme. That keeps the suite green while showing the contract ahead of time.
- Specs that change state (lexicon add, queue actions) use unique synthetic terms so they can run in any order; `workers: 1` keeps them from interleaving. A spec that disturbs the stack (`@reload` restarts postgres) waits for readiness and one successful query before it ends, so the next spec finds a healthy stack.
- Console specs find elements by label, role or `data-testid`; never by CSS class.
- Every task that touches a request path, persistence, the console or the LLM tier adds or extends a spec here (definition of done).
