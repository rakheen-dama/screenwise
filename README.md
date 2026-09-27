# Screenwise

Profanity, hate-speech and restricted-name screening for short user text, built for South African languages and culture. First use case: group names up to 100 characters.

This repository is set up to be built largely by Claude Code agents, with humans steering, reviewing and owning the sensitive data.

## Start here

| You are | Read |
| --- | --- |
| A human starting or running the build | [docs/guides/HUMAN-AI-PLAYBOOK.md](docs/guides/HUMAN-AI-PLAYBOOK.md) |
| Claude Code | [CLAUDE.md](CLAUDE.md), loaded automatically |
| Anyone wanting the design | [docs/design/README.md](docs/design/README.md) |
| Anyone wanting the plan | [docs/plan/ROADMAP.md](docs/plan/ROADMAP.md) and `python3 scripts/tasks.py status` |

## Stack

Java 25, Spring Boot 4, Maven, PostgreSQL (pg_trgm, pgvector), Thymeleaf and HTMX for the admin console, Anthropic models through Spring AI for deep review. Unit tests in Maven; Playwright end-to-end tests against a Compose test stack; no Testcontainers.

## Commands

```bash
./scripts/doctor.sh            # can this machine run the stacks?
./scripts/verify.sh            # unit tests, coverage, static checks (fast)
./scripts/e2e.sh               # build image, start prof-test, run Playwright, tear down
docker compose up --wait       # prof-dev: local Postgres, extensions created automatically
./mvnw -pl screenwise-core test   # fast loop on the engine
python3 scripts/tasks.py status   # where the build stands
```

Two Compose stacks, both named so `docker ps` groups them: `prof-dev` (Postgres on 5432, Keycloak on 8180, app from your IDE) and `prof-test` (Postgres on 5433, Keycloak on 8181, app image on 8081, fresh every run). Keycloak issues the API tokens from a pre-created realm (`keycloak/`). Nothing is installed by hand.

## Layout

```
screenwise-core/   pure-Java screening engine (no Spring)
screenwise-app/    Spring Boot app: API, persistence, deep review, admin console
e2e/               Playwright tests (API and console) against prof-test; the integration layer
db/init/           Postgres extension bootstrap for both stacks
data/              human-curated lexicon, restricted names, vocabulary, golden set
docs/design/       the design, split by topic
docs/adr/          architecture decision records
docs/plan/         roadmap, task files, progress log, human inbox
docs/standards/    coding, testing, security, sensitive-content rules
docs/guides/       human-AI playbook
.claude/           agents, slash commands, permissions, hooks
scripts/           verify gate, task tool, autonomous loop
```
