# Prerequisites

Nothing is installed by hand except the tools below. Postgres extensions, seed data and test users come from the Compose stacks and the `e2e` profile. `./scripts/doctor.sh` tells you whether this machine can run the dev and test stacks. It reports and never fixes anything. It exits 0 only when every check passes.

```bash
./scripts/doctor.sh              # starts prof-dev if it is not running, checks its extensions, removes its containers again (volume kept)
./scripts/doctor.sh --no-stack   # skip that; only an already running prof-dev is checked
```

## What the doctor checks

| Line | Meaning when it fails | Fix |
| --- | --- | --- |
| `java 25 required` | `java -version` is older than 25, or missing | Install a Java 25 JDK (Temurin) and put it first on `PATH` |
| `maven not found` | Neither `./mvnw` nor `mvn` is available | `./mvnw` is committed; restore it from git |
| `node 22+ required` | Node is older than 22, or missing; the `e2e/` Playwright project needs it | Install Node 22 LTS or later (for example with `nvm install 22`) |
| `gh cli missing` | The GitHub CLI is missing; agents use it to open PRs | Install `gh` and run `gh auth login` |
| `python3 missing` | `scripts/tasks.py` cannot run | Install Python 3 |
| `docker not installed` / `docker is not running` | The Docker CLI is missing or the daemon is not reachable. The Compose and extension checks are skipped, so this is the line to act on | Install Docker, or start Docker Desktop (or the daemon) |
| `docker compose v2 missing` | `docker compose` (the v2 plugin) is not available | Update Docker; the legacy `docker-compose` v1 binary is not enough |
| `port 5432/5433/5434/8081/8082/8092/8180/8181/8182 in use by something else` | Another process holds a port that `prof-dev` (5432, Keycloak 8180), `prof-test` (5433, 8081, Keycloak 8181) or `prof-staging` (5434, 8082, proxy 8092, Keycloak 8182) needs. A port held by a `prof-` container passes | Stop the other process (`ss -ltnp 'sport = :<port>'` on Linux, `lsof -iTCP:<port> -sTCP:LISTEN` on macOS, shows it). Do not change the stacks' ports |
| `port <n> in use (owner unknown: docker is not running)` | The port is taken and, with Docker down, the doctor cannot tell whether a `prof-` container holds it | Start Docker and run the doctor again |
| `port <n> not checked` | Neither `lsof` nor `ss` is installed, so the doctor cannot tell whether the port is free | Install `iproute2` (Linux) or `lsof` (macOS ships it) |
| `prof-dev postgres missing extensions` | The dev database lacks `pg_trgm` or `vector` | Reset the volume: `docker compose -p prof-dev -f docker-compose.yml down -v && docker compose -p prof-dev -f docker-compose.yml up --wait` (pinned, so an exported `COMPOSE_FILE` cannot aim `-v` at another stack). The init script runs only when a volume is first created |
| `prof-dev extension query failed` | `docker exec` or `psql` in `prof-dev-postgres` failed, so the doctor could not count the extensions. Not a reason to reset the volume | `docker compose -p prof-dev -f docker-compose.yml logs postgres` |
| `prof-dev did not become healthy` | The doctor started `prof-dev` and it was not healthy within 120 s | `docker compose -p prof-dev -f docker-compose.yml logs postgres`; a stale volume from an older image is the usual cause (reset as in the row above) |
| `info ... skipped` | Not a failure: the extension check was skipped (`--no-stack`, Docker is down, or Compose v2 is missing) | Run the doctor without `--no-stack` once Docker is up |

## How the extensions get there

- `db/init/01-extensions.sql` is mounted into `/docker-entrypoint-initdb.d` in both `docker-compose.yml` (`prof-dev`) and `docker-compose.test.yml` (`prof-test`). It runs `CREATE EXTENSION IF NOT EXISTS` for `pg_trgm` and `vector` the first time a volume is created. The `pgvector/pgvector` image ships both.
- The Compose health checks wait for both extensions, so `docker compose up --wait` returns only once they exist.
- The first Flyway migration (T-011) repeats `CREATE EXTENSION IF NOT EXISTS`, which covers a database created outside Compose.

## How the app checks them

The `db-extensions` health indicator queries `pg_extension` and belongs to the readiness group (`/actuator/health/readiness`). If `pg_trgm` or `vector` is absent, readiness is DOWN and the details (where shown) name the missing extension, for example `{"missing":["vector"]}`. Details are shown only in the `e2e` profile. If the query itself fails, the indicator is DOWN too.

## Running the app on prof-dev

The app has no default datasource and no default token issuer (ADR 0010), so without them it stops at start-up rather than guess. `docker compose up --wait` starts Postgres and Keycloak (`http://localhost:8180`, admin console `admin` / `admin`) with the `screenwise` realm from `keycloak/screenwise-realm.json`: clients `client-a`, `client-b`, `client-limited` and `screenwise-ops` (secret `<client id>-local-secret`) and users `reviewer`, `editor` and `approver` (password = user name). With `prof-dev` up:

```bash
export SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/screenwise
export SPRING_DATASOURCE_USERNAME=screenwise
export SPRING_DATASOURCE_PASSWORD=screenwise   # local prof-dev only, as in docker-compose.yml
export SCREENWISE_API_AUTH_ISSUER=http://localhost:8180/realms/screenwise
export SCREENWISE_API_AUTH_AUDIENCE=screenwise-api
export SCREENWISE_API_AUTH_JWK_SET_URI=http://localhost:8180/realms/screenwise/protocol/openid-connect/certs
export SCREENWISE_API_AUTH_CLIENT_ID_CLAIM=azp   # Keycloak names the client in azp
./mvnw -pl screenwise-app spring-boot:run
```

Then, from another shell:

```bash
curl -s localhost:8080/actuator/health/readiness
TOKEN=$(curl -s -d grant_type=client_credentials -d client_id=client-a -d client_secret=client-a-local-secret \
  -d 'scope=screenwise.screen screenwise.read' \
  http://localhost:8180/realms/screenwise/protocol/openid-connect/token | python3 -c 'import sys,json; print(json.load(sys.stdin)["access_token"])')
curl -s -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"text":"Riverbank Runners Club","textType":"GROUP_NAME"}' localhost:8080/v1/screen
```

A token carries only the scopes it asks for (`screenwise.screen`, `.read`, `.appeal`; `screenwise-ops` asks for `screenwise.ops`).

A fresh prof-dev database has an empty lexicon, and readiness stays DOWN until data is imported. Either import the synthetic examples (`docs/runbook/import.md`), or allow it for development:

```bash
export SCREENWISE_SNAPSHOT_ALLOW_EMPTY_LEXICON=true
```

### Admin console users on prof-dev

Nobody can sign in to `/admin` until users are configured, and a password must name its encoding. `{noop}` (plain text) is refused outside the `e2e` profile, so hash it first. `htpasswd` ships with macOS and most Linux distributions, and Spring accepts its `$2y$` bcrypt:

```bash
htpasswd -bnBC 10 "" 'choose-a-password' | tr -d ':\n'; echo      # prints $2y$10$...
export SCREENWISE_CONSOLE_USERS_0_USERNAME=me
export SCREENWISE_CONSOLE_USERS_0_PASSWORD='{bcrypt}$2y$10$...'    # single quotes: $ is literal
export SCREENWISE_CONSOLE_USERS_0_ROLES_0=reviewer
export SCREENWISE_CONSOLE_USERS_0_ROLES_1=lexicon_editor
```

A lexicon term added from the console is a draft until a different user with the `approver` role activates it on the drafts page, so to try the whole flow in prof-dev configure two users (`..._USERS_1_...`).

Roles: `reviewer` (review queue), `lexicon_editor` (lexicon list and add), `approver` (lexicon drafts: activate or reject), `legal_editor` and `auditor` (no pages yet). The `e2e` profile does not start outside prof-test (`TestProfileGuard`), so its test users are not an option here.
