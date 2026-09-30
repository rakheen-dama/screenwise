# Deploying Screenwise

How an environment is started, fed with data, updated and rolled back, the same way every time. What an operator watches once it runs is in `operations.md`; every setting is in `configuration.md`; importing data is in `import.md`. `docker-compose.staging.yml` (`prof-staging`) is this runbook as a Compose file, and a full `./scripts/e2e.sh` run proves it on every PR.

## What is deployed

- **One image**, built from the repository's `Dockerfile`. Base images are pinned by digest. The image runs as uid 10001, with java as PID 1 so that `SIGTERM` drains requests and the decision writer. It carries its SBOM at `META-INF/sbom/application.cdx.json` inside the jar. CI builds it and scans it with Grype: a critical advisory that has a fix fails the `e2e` job (`scripts/lib/prof-staging.sh`). Tag images with the git commit. The commit is also the normaliser's version (inbox, 2026-09-26).
- **Postgres 17** with `pg_trgm` and `vector`. The extensions are created by a superuser before the service first starts; `db/init/` shows how. The service migrates its own schema with Flyway at start-up.
- **A token issuer** for client credentials (`screenwise.api.auth.*`, ADR 0010), with client secrets in the secret store. prof-staging's Keycloak (dev mode, the repository's realm with public secrets) is for tests only; never import `keycloak/screenwise-realm.json` into a deployment's issuer.
- **A TLS-terminating proxy or load balancer** in front of the instances. It routes only `/v1/` and `/v3/api-docs`. It must set `X-Forwarded-Proto: https` itself: the app believes that header from any private-range address. It appends the client's address to `X-Forwarded-For`, as managed load balancers do. It clears `X-Forwarded-Host`, `X-Forwarded-Prefix` and `Forwarded` from the client, and sets `X-Forwarded-Port` to 443. `deploy/staging/nginx.conf` is the reference. Before `/admin` is routed (Phase 2), give the proxy a fixed host name and reject any other `Host`, because the console's login redirect is built from the request's host.

**Hosting target.** The design asks for a South African region and at least two instances (design section 15, Deployment). Nothing here depends on a provider: any container platform that runs an OCI image with environment variables, probes and a grace period will do. Choosing one is the owner's call at this task's gate. Once there is a collector, span export follows the rule in `operations.md` (Logs and traces).

## Per instance

| Setting | Value | Why |
| --- | --- | --- |
| `SPRING_PROFILES_ACTIVE` | `prod` | Trusts the proxy's forwarded headers and sets the `Secure` session cookie (`application-prod.yml`) |
| Memory limit | 1 GiB (512 MiB at least) | Heap is 75% of it (`JAVA_TOOL_OPTIONS` in the image). A reload briefly holds the old and the new snapshot, plus the result cache |
| CPU | 2 (1 at least) | Virtual threads serve requests; CPU goes to the engine and JSON. The latency gate was measured on CI's runner; run the capacity profile (`perf/README.md`) on the target size before relying on it there |
| Instances | 2 or more, behind the load balancer | Rate limits are per instance, so N instances allow N times the configured rate (`configuration.md`) |
| Grace period | 45 s | Spring's shutdown phase is 30 s, and the writer drains within `stop-timeout` (20 s) inside it |
| Database connections | pool size (10) plus 1 per instance | The version listener holds its own connection outside the pool |

### Probes

| Probe | Path | Meaning | Orchestrator action |
| --- | --- | --- | --- |
| Liveness | `GET /actuator/health/liveness` | The JVM runs and the context started | Restart after about 3 failures in a row. Start checking only after the start-up allowance (30 s), because Flyway runs first |
| Readiness | `GET /actuator/health/readiness` | `readinessState`, `db-extensions` (Postgres reachable with both extensions) and `snapshot` | Take the instance out of the load balancer while it is DOWN; never restart for it |

Both probes are open without a token. Their bodies say only `UP` or `DOWN`. With a `screenwise.ops` token they show every component and its details (`show-details: when-authorized`). Probes and the metrics scraper reach instances directly; the proxy does not route `/actuator`.

Readiness is DOWN in three cases:

- **The lexicon is empty** (T-031, owner 2026-09-25). The served snapshot has no ACTIVE lexicon entries, which is normal on a new database until the first import. The `snapshot` component says `no ACTIVE lexicon entries`. Import data (below); readiness turns UP within seconds, without a restart. Never set `allow-empty-lexicon` to get past this in a deployed environment.
- **The database is unreachable, or an extension is missing** (`db-extensions` DOWN, with `missing` or `error` in its details). Fix the database. Readiness follows within 5 s (the check is cached for that long).
- **The instance is starting or stopping** (`readinessState`).

**DEGRADED is not DOWN** (T-032). The `snapshot` component stays UP with `state: DEGRADED` when a reload failed. The instance keeps serving the last good snapshot, and every instance fails the same bad data at once, so taking them out of traffic would stop the service over a problem that does not change its answers. Alert on it instead; what to do is in `operations.md` (When an instance is DEGRADED).

## First start of an environment

1. Create the database, and the extensions as a superuser (`db/init/`). Create the application role (`operations.md`, Audit log).
2. Put the secrets in the platform's secret store: the database password, and later `SCREENWISE_RETENTION_SALT` (32 or more random characters, never changed).
3. Set the environment from `configuration.md`. That means the required block, plus `SPRING_PROFILES_ACTIVE=prod`, plus retention for production (`SCREENWISE_RETENTION_ENABLED=true`, `SCREENWISE_RETENTION_PERIOD=730d`, the salt).
4. Start the instances. Flyway migrates, liveness turns UP, and readiness stays DOWN on the empty lexicon. That is expected.
5. Import the data from a checkout of the merged `main` commit, as a one-off run of the same image (`import.md`):
   ```bash
   docker run --rm --env-file <the instance's environment> -v "$PWD/data:/data:ro" <image> \
     --screenwise.import=/data --operator=<your name> --revision=$(git rev-parse HEAD) --dry-run
   # then the same without --dry-run
   ```
   On Kubernetes the same arguments go in a Job.
6. Readiness turns UP on every instance within a minute. `/actuator/info` (with an ops token) shows the lexicon version and each policy profile's version, all the same on every instance.
7. Route the proxy to the instances. Check that `/admin` and `/actuator` answer 404 through it (`staging.spec.ts` does this for prof-staging).

`prof-staging` runs exactly these steps. See the header of `docker-compose.staging.yml` to do it by hand.

## Releasing a new image

A rolling update: start a new instance, wait for readiness, stop an old one, and repeat. Every instance migrates on start. Flyway takes a lock, so two starting together is safe. Migrations are forward-only and must stay compatible with the previous release while both run, so a migration that drops or renames something waits for the release after the one that stopped using it.

**Rolling back an image** is redeploying the previous tag. The schema stays where the newer release left it, which the forward-only rule makes safe for the release before. Never edit or delete a migration to roll back.

## Data changes

| Change | How | Takes effect |
| --- | --- | --- |
| Lexicon, restricted names, vocabulary | A reviewed data PR, merged, then the import from that commit (`import.md`) | Every instance reloads on the notification, within seconds; the poll catches a missed one within 60 s |
| Policy profile rules | A new version in `policy_profile`, activated in one transaction (`operations.md`, Policy profiles) | Same |

### Rolling back a lexicon version

The import writes what differs between the files and the database, and records a new `lexicon_version`. Rolling back is importing the previous files:

1. Check out the commit that was last imported correctly. The `data.import` row in `audit_log` names each import's revision.
2. Dry-run the import from it. The report lists the rows it would change back.
3. Import it. This records a new, higher version whose content matches the old one. Decisions keep naming the version they were made under, so the bad version stays on record.

What an import cannot undo:

- **Rows the bad commit added.** They stay ACTIVE: retiring by import is not supported yet (`import.md`), and the console cannot retire an ACTIVE entry either. Until the importer can retire rows, removing a bad new row is a database change that a human makes and reviews, like a policy activation. It must record a new `lexicon_version` so that the instances reload.
- **Rows the console changed since.** The importer refuses to overwrite console rows.

### Rolling back a policy version

Retire the bad version and set the previous one ACTIVE again, in one transaction (`operations.md`, Policy profiles):

```sql
BEGIN;
UPDATE policy_profile SET status = 'RETIRED' WHERE name = 'default' AND status = 'ACTIVE';
UPDATE policy_profile SET status = 'ACTIVE' WHERE name = 'default' AND version = <previous>;
COMMIT;
```

## The console in shadow mode

Shadow mode needs no reviewer action. The client ignores verdicts, and the REVIEW queue can wait for Phase 2. The security standard wants OIDC console login, login throttling and an absolute session lifetime before `/admin` is exposed beyond prof-dev (T-013 follow-ups 1, 2, 6 and 10), and those are Phase 2 work. So the shadow deployment:

- configures **no console users** (`screenwise.console.users` unset), so nobody can sign in;
- does **not route `/admin`** through the proxy.

The human confirms this at the T-039 gate. If an operator needs the console before Phase 2, reach one instance directly over a port-forward, with a user configured for that session only.

## Proving it: prof-staging

`docker-compose.staging.yml` starts Postgres (5434), Keycloak (8182), the app (8082, direct) and an nginx proxy (8092) with profile `prod`. Credentials come from `STAGING_DB_PASSWORD` and `STAGING_KEYCLOAK_ADMIN_PASSWORD`. A full `./scripts/e2e.sh` does all of the following after the prof-test suite:

- builds the image and scans it;
- starts prof-staging with random credentials;
- imports `data/examples`;
- runs `@smoke` and `@staging`: HSTS and the `Secure` cookie behind `X-Forwarded-Proto: https`, 404 for `/admin` and `/actuator` through the proxy, and health details for operators only.

Its app log lands in `e2e/output/staging-app.log`.
