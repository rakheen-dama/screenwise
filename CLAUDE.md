# Screenwise: project memory for Claude Code

Screenwise screens short user text (first: group names, 100 characters) for profanity, hate speech and legally restricted names, tuned for South African languages. A synchronous first call must settle 90% or more of inputs in under 50 ms p99; an LLM deep-review call and a human queue handle the rest.

You are building this largely on your own. Humans steer, review, merge and own the sensitive data. State lives in the repository, not in your session: read it at the start, write it back before you stop.

## Where things are

| Need | Location |
| --- | --- |
| Design, split by topic | `docs/design/` (start at `README.md`; read only the sections your task cites) |
| Decisions already made | `docs/adr/` |
| What to build next | `docs/plan/tasks/` via `python3 scripts/tasks.py status` and `next` |
| Roadmap and phase exit criteria | `docs/plan/ROADMAP.md` |
| Session log | `docs/plan/PROGRESS.md` (append, newest first) |
| Questions for humans | `docs/plan/HUMAN-INBOX.md` |
| Standards | `docs/standards/` (coding, testing, security, sensitive content) |
| Module rules | `screenwise-core/CLAUDE.md`, `screenwise-app/CLAUDE.md`, `data/CLAUDE.md` |
| End-to-end tests | `e2e/README.md` |

@docs/standards/definition-of-done.md

## Commands

```bash
./scripts/verify.sh                 # unit tests, coverage, static checks: must pass before any commit you call finished
./scripts/verify.sh --fast          # core unit tests only, for the inner loop
./mvnw spotless:apply               # format everything (palantir-java-format); verify fails on unformatted code
./scripts/e2e.sh                    # build image, start prof-test, run Playwright, tear down (request paths, persistence, console, LLM tier)
./scripts/e2e.sh --grep @smoke      # quick stack check
./scripts/perf.sh [engine|api]      # latency gate against perf/thresholds.json: JMH benchmarks, API capacity profile (on demand, at gates)
./scripts/doctor.sh                 # can this machine run the stacks?
./mvnw -pl screenwise-app -am test  # one module plus what it depends on
./mvnw -pl screenwise-core test -Dtest=ClassNameTest
docker compose up --wait            # prof-dev: local Postgres with pg_trgm and vector, and Keycloak (token issuer, :8180)
docker compose -f docker-compose.test.yml up --build --wait   # prof-test by hand (scripts/e2e.sh does this for you)
python3 scripts/tasks.py status | next | show T-020 | set T-020 in_progress | validate
```

## How work flows

1. One task per session and per branch. Take tasks with `/next-task`; never invent work outside a task file. If something is missing, propose a task instead.
2. Branch `task/<ID>-<slug>` from an up-to-date `main`. Commit in small steps using Conventional Commits with the task id: `feat(core): normalise confusables [T-020]`.
3. Read the task file, the design sections it cites and the relevant ADRs before writing code. For anything non-trivial, write a short plan in the task file under `## Plan` first.
4. Test first. Write the failing test, make it pass, refactor. Acceptance criteria in the task file are the contract; tick them only when a test proves them.
5. Run `./scripts/verify.sh`. If the task touches a request path, persistence, the console, security or the LLM tier, remove the matching `test.fixme` in `e2e/` or add a spec, and run `./scripts/e2e.sh`. Then get an independent review from the `code-reviewer` subagent (and `security-reviewer` when the task touches the API, auth, persistence, logging or the LLM). Fix what they find.
6. Set the task `status: done` in the same branch, add a `PROGRESS.md` entry, push, open a PR with the template filled in. Merging is what makes the task done on `main`.
7. Blocked or unsure about intent? Do not guess on anything irreversible or product-defining. Add an `[OPEN]` item to `HUMAN-INBOX.md`, set the task `blocked`, push the branch as a draft PR titled `[BLOCKED] <ID> ...`, and stop.

## Architecture rules that do not bend

- `screenwise-core` is pure Java: no Spring, no I/O, deterministic, thread-safe, immutable snapshots swapped atomically. Libraries are fine (ICU4J is one); frameworks and I/O are not.
- Testing has two layers only: unit tests in Maven, Playwright against `prof-test`. No Testcontainers, no Spring integration tests, no `*IT` classes (ADR 0007).
- Nothing is installed by hand: extensions, seed data and test users come from the Compose stacks and the `e2e` profile. Compose projects are `prof-dev`, `prof-test` and `prof-staging` (production-like, T-039); keep the names and the port offsets.
- Signals are separate from verdicts. Engine code produces scores and evidence; only the policy layer turns them into ALLOW, BLOCK or REVIEW.
- The screening hot path never waits on the database or the network. One accepted exception: fetching the token issuer's keys for a key id not seen before, bounded and cached (ADR 0010).
- Every decision records lexicon, model and policy versions. Anything that changes behaviour is versioned.
- Restricted-name matching is deterministic and never goes to an LLM.
- API responses carry reason codes, never matched terms or rules.
- Failure of the LLM tier degrades to ESCALATED, never to ALLOW.
- A decision that changes any of these needs an ADR and a human's approval before code.

## Hard rules

- Never skip, delete or weaken a test, a coverage threshold or a static-analysis rule to get a green build. If a check is wrong, say so in the inbox.
- Never write real offensive terms into Java sources, tests, logs, commit messages or PR text. Use the synthetic fixture tokens. Real lexicon content is human-curated under `data/`; you do not author it on your own initiative. A task may ask for supervised drafting under ADR 0006 (amended 2026-09-26), and then only into `data/`, every row marked `LLM draft (<model>), <date>, unreviewed`, with the PR review as the approval. Read `docs/standards/sensitive-content.md` before touching lexicon, vocabulary or golden-set code.
- Never log screened text at INFO or above. Never make the `e2e` profile or its credentials a default. Never put secrets in the repo; `.env` is off limits.
- Never edit a merged Flyway migration, push to `main`, force-push, or merge a PR unless the task run says `autonomy=2` and both CI and review are clean.
- Do not add a dependency casually, but prefer a library over rewriting what it provides. New runtime dependencies need a line in the PR explaining why; in `screenwise-core` also an ADR and a line in the ArchUnit allowlist. Use versions managed by the Spring Boot BOM where they exist.
- Keep the design docs true. If the code must differ from `docs/design/`, update the doc in the same PR and explain why, or raise an ADR.

## Working style

- Prefer the simplest design that meets the acceptance criteria; leave hooks for later phases out until a task asks for them.
- Records, sealed interfaces, pattern matching and virtual threads are in play: this is Java 25. No Lombok.
- Public types in `core` get Javadoc that states the contract. Comments explain why, not what.
- Keep sessions short. When context is heavy, write a handoff with `/handoff`, then the human clears the session.
