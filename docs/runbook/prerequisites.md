# Prerequisites

Nothing is installed by hand except the tools below. Postgres extensions, seed data and test users come from the Compose stacks and the `e2e` profile. `./scripts/doctor.sh` tells you whether this machine can run the dev and test stacks. It reports and never fixes anything. It exits 0 only when every check passes.

```bash
docker compose up --wait     # start prof-dev first so the doctor can check its extensions
./scripts/doctor.sh
```

## What the doctor checks

| Line | Meaning when it fails | Fix |
| --- | --- | --- |
| `java 25 required` | `java -version` is older than 25, or missing | Install a Java 25 JDK (Temurin) and put it first on `PATH` |
| `maven not found` | Neither `./mvnw` nor `mvn` is available | `./mvnw` is committed; restore it from git |
| `node 22+ required` | Node is older than 22, or missing; the `e2e/` Playwright project needs it | Install Node 22 LTS or later (for example with `nvm install 22`) |
| `gh cli missing` | The GitHub CLI is missing; agents use it to open PRs | Install `gh` and run `gh auth login` |
| `python3 missing` | `scripts/tasks.py` cannot run | Install Python 3 |
| `docker not running` | The Docker CLI is missing or the daemon is not reachable | Start Docker Desktop (or the daemon) |
| `docker compose v2 missing` | `docker compose` (the v2 plugin) is not available | Update Docker; the legacy `docker-compose` v1 binary is not enough |
| `port 5432/5433/8081 in use by something else` | Another process holds a port that `prof-dev` (5432) or `prof-test` (5433, 8081) needs. A port held by a `prof-` container passes | Stop the other process (`lsof -iTCP:<port> -sTCP:LISTEN` shows it). Do not change the stacks' ports |
| `prof-dev postgres missing extensions` | The dev database lacks `pg_trgm` or `vector` | Reset the volume: `docker compose down -v && docker compose up --wait`. The init script runs only when a volume is first created |
| `info prof-dev not running` | Not a failure: the extension check was skipped | `docker compose up --wait`, then run the doctor again |

## How the extensions get there

- `db/init/01-extensions.sql` is mounted into `/docker-entrypoint-initdb.d` in both `docker-compose.yml` (`prof-dev`) and `docker-compose.test.yml` (`prof-test`). It runs `CREATE EXTENSION IF NOT EXISTS` for `pg_trgm` and `vector` the first time a volume is created. The `pgvector/pgvector` image ships both.
- The Compose health checks wait for both extensions, so `docker compose up --wait` returns only once they exist.
- The first Flyway migration (T-011) repeats `CREATE EXTENSION IF NOT EXISTS`, which covers a database created outside Compose.

## How the app checks them

The `db-extensions` health indicator queries `pg_extension` and belongs to the readiness group (`/actuator/health/readiness`). If `pg_trgm` or `vector` is absent, readiness is DOWN and the details (where shown) name the missing extension, for example `{"missing":["vector"]}`. Details are shown only in the `e2e` profile. If the query itself fails, the indicator is DOWN too.

## Running the app on prof-dev

The app has no default datasource, so it fails to start rather than guess a database. With `prof-dev` up:

```bash
export SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/screenwise
export SPRING_DATASOURCE_USERNAME=screenwise
export SPRING_DATASOURCE_PASSWORD=screenwise   # local prof-dev only, as in docker-compose.yml
./mvnw -pl screenwise-app spring-boot:run
curl -s localhost:8080/actuator/health/readiness
```
