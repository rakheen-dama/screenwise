# Human-AI playbook: from empty repository to production

This is the operating manual for building Screenwise with Claude Code doing most of the engineering and you steering. Read sections 1 to 4 once, do Day 0, then live in section 6.

The idea in one paragraph: **the repository is the shared brain.** Tasks, decisions, progress and questions are files. Every agent session starts cold, reads those files, does one task on one branch, proves it with tests, gets an independent review, opens a PR and writes its state back. Because nothing important lives in a chat session, you can run one session or ten, today or next week, on Fable or Opus, and the build carries on.

---

## 1. Who does what

| You (humans) | Agents (Claude Code) |
| --- | --- |
| Decide product, legal and risk questions; answer `HUMAN-INBOX.md` | Plan phases into tasks, draft ADRs |
| Own all real sensitive data: lexicon, restricted names, golden set, vocabulary sources (`H-` tasks) | Build engine, API, persistence, admin console, tests, docs, tooling |
| Approve plans, ADRs and phase gates by merging their PRs | Implement one task per branch, test-first, to an open PR |
| Review and merge PRs (or sample them, at autonomy level 2) | Review each other with fresh context before you ever look |
| Hold the secrets, the GitHub admin rights and production | Never see `.env`, never push to `main`, never force-push |

The human data tasks are the critical path, not the code. Start H-002 to H-005 in week one.

---

## 2. Prerequisites

- macOS or Linux with: JDK 25 (Temurin or similar), Maven 3.9+, Docker Desktop with Compose v2, Node 22+ (for the Playwright project), `git`, GitHub CLI `gh` (logged in), `python3`. `./scripts/doctor.sh` checks all of it.
- Claude Code installed and signed in, on a plan or API key that gives you **Fable** and **Opus**. Check inside a session with `/model`.
- A private GitHub repository you administer.

---

## 3. How the two models are used

Fable is the stronger and heavier model; Opus is fast and very capable on well-specified work. Use each where it pays.

| Use Fable for | Use Opus for |
| --- | --- |
| `/plan-phase`, `/phase-gate`, `/review-pr`, ADRs | Most implementation tasks |
| Tasks marked `model: fable`: normalisation, matching, fuzzy matching, policy engine, engine snapshot, hot reload, async persistence, security | Tasks marked `model: opus`: tooling, types, loaders, schema, endpoints, observability, benchmarks, packaging |
| The `code-reviewer` and `architect` subagents (already set in `.claude/agents/`) | The `implementer`, `test-engineer` and `security-reviewer` subagents |
| Untangling a task that failed twice | Routine fixes from review comments |

Each task file names its model, and the loop script passes it to `claude --model`. In an interactive session, start with `claude --model opus` or `claude --model fable`, or switch with `/model`. Writing on one model and reviewing on the other is deliberate: a different model catches different mistakes.

If usage limits bite, set `MODEL_OVERRIDE=opus` for the loop and keep Fable for planning, gates and reviews.

---

## 4. What is in the repository for the agents

| Piece | What it does |
| --- | --- |
| `CLAUDE.md` (root and per module) | Standing instructions loaded into every session |
| `.claude/commands/` | `/next-task`, `/plan-phase`, `/review-pr`, `/phase-gate`, `/status`, `/adr`, `/handoff` |
| `.claude/agents/` | `architect`, `implementer`, `code-reviewer`, `security-reviewer`, `test-engineer` |
| `.claude/settings.json` | Allowed commands, things that need your approval, things that are forbidden |
| `.claude/hooks/` | Session-start status injection; a guard that blocks skipped tests, force-pushes and pushes to `main` |
| `scripts/verify.sh` | The fast gate: unit tests, coverage, static checks |
| `scripts/e2e.sh` | The slow gate: builds the image, starts `prof-test`, runs Playwright, tears down |
| `scripts/doctor.sh` | Checks the machine can run both stacks; installs nothing |
| `docker-compose.yml`, `docker-compose.test.yml` | `prof-dev` (your database) and `prof-test` (fresh every run); extensions created automatically |
| `e2e/` | Playwright tests, the project's integration layer (ADR 0007) |
| `scripts/tasks.py` | Reads task files; decides what is ready |
| `scripts/claude-loop.sh` | Runs tasks back to back, one fresh session each |
| `docs/plan/`, `docs/adr/`, `docs/design/`, `docs/standards/` | The shared brain |

---

## 5. Day 0: one-time setup (about an hour)

This is task **H-001**.

1. **Open a terminal in the project folder** and check the toolchain:
   ```bash
   ./scripts/doctor.sh          # java 25, maven, docker, node 22, gh, free ports
   docker compose up --wait     # prof-dev Postgres; extensions appear on their own
   ./scripts/doctor.sh          # now also confirms pg_trgm and vector are present
   python3 scripts/tasks.py validate
   ```
2. **Create the repository and push:**
   ```bash
   git init -b main
   chmod +x scripts/*.sh .claude/hooks/*
   python3 scripts/tasks.py set H-001 done
   git add -A && git commit -m "chore: scaffold repository"
   gh repo create <org>/screenwise --private --source . --push
   ```
3. **Edit `.github/CODEOWNERS`** with your GitHub handle, commit, push.
4. **Protect `main`** (GitHub, Settings, Branches): require a pull request, require the status check `build`, block force-pushes. For autonomy level 1 also require one approval; for level 2 leave approvals off so agents can merge green, reviewed PRs.
5. **Optional, recommended:** inside Claude Code run `/install-github-app`, add the `ANTHROPIC_API_KEY` repository secret, and rename `.github/workflows/claude-review.yml.disabled` to `.yml` to get an automatic Claude review on every PR.
6. **First agent session.** The scaffold has never been built (it was generated without access to Maven Central), so the first task proves it:
   ```bash
   claude --model opus
   ```
   then type:
   ```
   /next-task T-001
   ```
   Approve the permission prompts you are comfortable with. When the PR is open and CI is green, review it and merge. You now have a proven build.
7. **Then T-006 and the skeleton.** After T-001 and T-002 merge, run `/next-task T-006` (prerequisites check), then the skeleton tasks T-010 to T-015 in order. T-014 is the first time `./scripts/e2e.sh` runs the whole stack; expect it to need a supervised session. When T-015's gate report is merged you have a deployed, tested skeleton and the thickening backlog opens up.
8. **Start the human data tasks** H-002 to H-006. Put owners and dates in each file. Answer the open item in `docs/plan/HUMAN-INBOX.md`.

---

## 6. Running the build

### 6.1 The task loop

```
  tasks.py next --> branch task/<ID> --> read task + design + ADRs --> plan
        ^                                                              |
        |                                                        tests first
   you merge PR <-- PR + CI <-- reviewer subagents <-- verify.sh <-- build
        |
   (blocked?) --> HUMAN-INBOX.md + draft PR --> you answer --> /next-task <ID>
```

### 6.2 Three ways to run it

**Supervised (start here, first week).** One task at a time, you watching.
```bash
claude --model opus        # or fable, as the task file says
/next-task                 # or /next-task T-020
```
Read the plan it writes into the task file before it codes; interrupt with Esc if the plan is wrong. Afterwards `/clear` or quit; start a new session for the next task. One task per session keeps context clean and quality high.

**Batch autonomous (once you trust the loop).** Agents may merge their own PRs, edit `scripts/`, `e2e/` config, the `Dockerfile` and Compose files. They still cannot touch `.github/`, `.claude/`, or `data/` unattended, and hooks and `settings.json` are locked to humans.
```bash
MAX_TASKS=8 ./scripts/claude-loop.sh                 # the loop merges each green, approved PR, then starts the next task
AUTONOMY=1 ./scripts/claude-loop.sh                  # one task, then stop: you merge the PR
PERMISSION_MODE=auto ./scripts/claude-loop.sh        # if your plan offers auto mode
```
Each task gets a fresh headless session on the model its file names. The loop is strictly serial: a task's PR is merged before the next task starts, so every branch is cut from a `main` that holds all earlier work. The script decides the merge, not the model. It waits for CI on the PR (CodeRabbit's review included), and merges (squash) only when every check passed, every review comment on the current code has a reply on its thread (fixed in a commit, or why not), the PR carries the `agent-approved` label (added by `/next-task` only after the final reviewer verdicts are APPROVE), and the task is not `human_gate: true`. A session that exits with its task unfinished (uncommitted changes, or no PR yet; typically it ended its turn to "wait" for something, which ends a headless run) is resumed with `claude -p --resume`, up to `MAX_RESUMES` times, and an unfinished task branch left by an earlier run is resumed when the loop starts. Red CI or unanswered review comments get one repair session on the same branch. A PR that still cannot land stops the loop instead of stacking the next task on stale code; so does any non-draft task PR left open when the loop starts. Draft `[BLOCKED]` PRs are parked and do not stop it. The loop also stops when nothing is ready, at `MAX_TASKS`, or when you `touch .claude-stop` (the loop removes the file when it obeys it, so the next run starts normally). Logs land in `logs/`. At autonomy 1 the loop runs one task and stops, because the next task would be built without the unmerged one. In headless runs anything in the `ask` list of `.claude/settings.json` is refused, which is intended: agents cannot change CI, hooks, scripts or `data/` unattended. Tasks that must touch those paths (T-001 for CI, T-004 for `data/`) say so in their file; run them supervised.

**Parallel (when independent tasks are ready).** `python3 scripts/tasks.py next --all` lists every ready task. Run one session per task in separate git worktrees so they do not collide:
```bash
claude --worktree T-023 --model opus     # then: /next-task T-023
claude --worktree T-024 --model opus     # in another terminal: /next-task T-024
```
Two or three at once is the sweet spot; more than that and you become the bottleneck at review. The skeleton tasks T-010 to T-015 run one at a time. After the skeleton gate, good parallel sets: {T-020, T-025, T-030}, then {T-021, T-023, T-024}, then {T-036, T-037}.

### 6.3 Reading the state in two minutes

You never need to read branches or transcripts. Three things tell you everything:

```bash
python3 scripts/tasks.py report      # done, waiting for merge, blocked, questions for you, next milestone, what to do now
cat logs/SUMMARY.md                  # each agent's closing summary, in order, with cost
gh pr list                           # the PRs behind "waiting for merge" and "blocked"
```

`report` is what the loop prints when it stops. The two states that need you are "finished, waiting for merge" (merge it; at autonomy 2 this only happens for `human_gate` tasks or when CI or review was not clean) and "blocked" (answer the inbox item, then `/next-task <ID>`). `docs/plan/PROGRESS.md` is the longer history when you want the reasoning behind a change.

### 6.4 Your daily routine (20 to 40 minutes)

1. `python3 scripts/tasks.py report`: one screen of where things stand and what needs you.
2. **Inbox first.** Answer `[OPEN]` items in `docs/plan/HUMAN-INBOX.md`, mark them `[ANSWERED]`, commit, then `/next-task <ID>` to resume the blocked task. An unanswered inbox is the most common reason the build stalls.
3. **PRs.** For each open PR read, in this order: the task's acceptance criteria, the tests, the reviewer verdict in the PR, then the code. Section 7 lists what to look for. Merge, or comment and run `/next-task <ID>` to have the agent address comments on the same branch.
4. **Feed the loop.** Start the next batch.
5. **Human tasks.** Nudge H-002 to H-005.

### 6.5 Phase boundaries

- When the last task of a phase merges: `claude --model fable`, then `/phase-gate <n>`. Read the gate report, challenge the evidence, merge to sign off.
- Then `/plan-phase <n+1>` on Fable. It reads the code as it really is, writes task files and any ADRs, and opens a plan PR. **Review this PR harder than any code PR**: task boundaries, acceptance criteria and dependencies decide the quality of everything that follows. Merge to approve, and the loop has work again.
- Phases 2 to 4 have no task files yet on purpose. Planning them now would bake in guesses.

---

## 7. Keeping quality at production level

Agents are fast and literal. These habits keep them honest.

**What to check in a PR**
- Does every ticked acceptance criterion have a test that would fail if the behaviour broke? Open one test and ask "could this pass with the feature removed?"
- Did scope creep in? Extra abstractions, speculative options and drive-by refactors get sent back.
- Did any check get weaker? Search the diff for `@Disabled`, `skip`, `minimum`, `@SuppressWarnings`, `exclude`, and in `e2e/` for a `test.fixme` that was added rather than removed. The bash guard blocks the command-line shortcuts, not edits to the POM.
- Boundary changes have a Playwright spec. A PR touching migrations, repositories, controllers, security, templates or the provider with no change under `e2e/` is incomplete.
- Are design docs still true? If the code diverged, the PR must change the doc or raise an ADR.
- Hot-path PRs state before and after numbers.
- No real offensive terms anywhere in the diff (`docs/standards/sensitive-content.md`).

**Red flags: stop the loop and look**
- The same task fails twice, or a PR grows past about 800 changed lines: the task is too big or under-specified. Have `architect` split it.
- Review rounds that end in "fixed" without new tests.
- Coverage met by tests that assert nothing.
- An agent "working around" a rule in `CLAUDE.md`. Rules change by ADR, not by workaround.
- Dependencies appearing without a sentence of justification.

**Improve the system, not just the PR.** When you catch the same mistake twice, fix it at the source: add a line to the relevant `CLAUDE.md`, a rule to ArchUnit, a check to `verify.sh`, or a bullet to the reviewer agent. Keep `CLAUDE.md` short; every line costs context in every session. Changes to `.claude/`, `scripts/` and `.github/` are made by you, or by an agent in an interactive session where you approve the edit.

**Independent eyes.** Every task is reviewed by a subagent with fresh context on a different model from the one that wrote it, and optionally again in CI. At each gate, Fable audits the whole phase. Your review is the third line, not the first.

---

## 8. Context hygiene

- One task, one session, one branch. Start fresh sessions often; they are cheap because state is in the repo.
- If a session runs long, type `/handoff`. It writes the state into the task file and `PROGRESS.md`, pushes, and tells you the command for the next session.
- Do not paste large documents into chat. Put them in `docs/` and cite the path.
- Personal preferences go in `CLAUDE.local.md` (git-ignored), not in the shared `CLAUDE.md`.

---

## 9. When things go wrong

| Symptom | What to do |
| --- | --- |
| Loop says "no ready tasks" | `python3 scripts/tasks.py status`. Usually unmerged PRs, open inbox items or an unfinished `H-` task in a dependency chain |
| Task branch exists but the work is poor | Comment on the PR with what is wrong, then `/next-task <ID>`. To restart from scratch, close the PR and delete the branch yourself |
| `./scripts/e2e.sh` fails to start the stack | Read `e2e/output/stack-startup.log`. Usually a migration error or a port already in use (`docker ps`, look for a stray `prof-test-` container; `docker compose -f docker-compose.test.yml down -v`) |
| Playwright specs flaky | Never add retries or sleeps. Look for state leaking between specs (reuse of a synthetic term) or a missing `expect.poll` on an asynchronous path such as reload |
| Build red on `main` | Stop the loop (`touch .claude-stop`). One supervised session: "main is red, find the cause, fix on a branch `task/hotfix-...`, PR". Then ask why CI or the reviewers missed it and close that hole |
| Agent blocked by a permission in a headless run | Intended if it is on the `ask` list. Otherwise add a narrow `allow` rule to `.claude/settings.json` yourself |
| Agent wants to change an architecture rule | `/adr "<title>"`. You decide by merging or closing the ADR PR |
| A tool does not support Java 25 yet | Record it in the inbox with a fallback; do not downgrade Java. Revisit monthly |
| Costs or limits running hot | `MODEL_OVERRIDE=opus`, lower `MAX_TASKS`, keep Fable for plans, gates and reviews |
| Two parallel PRs conflict | Merge one; on the other run `/next-task <ID>` and tell it to rebase onto `main` and re-verify |

---

## 10. How you know you are done

The project is done when the Phase 3 gate passes (90% single-call resolution at the agreed error rates on audited traffic) and Phase 4's per-language criterion is being tracked on a dashboard. Before production traffic, a human confirms each of these:

- [ ] All phase gates merged with PASS, conditions closed.
- [ ] H-002 to H-006 complete; legal has signed off the restricted-names list; the information officer has signed off retention and cross-border transfer.
- [ ] Golden set at or above baseline for every launch language; random audit of auto-ALLOWs running weekly.
- [ ] Load test at expected peak meets the latency targets; rollback of lexicon, policy and model versions rehearsed.
- [ ] The e2e suite passes against staging (`E2E_BASE_URL`), not only against `prof-test`.
- [ ] Runbooks read and tried by someone who did not write them.
- [ ] A security review by a human specialist, in addition to the agent reviews.

---

## 11. Prompt cheat-sheet

```
/status                       where are we, what needs me
/next-task                    take the next ready task to a PR
/next-task T-026              take or resume a specific task
/next-task T-026 autonomy=2   ...and merge it if CI and review are clean
/review-pr 42                 independent review posted to the PR
/plan-phase 2                 break the next phase into tasks (Fable)
/phase-gate 1                 audit a phase against its exit criteria (Fable)
/adr "Durable decision queue" draft a decision record
/handoff                      write state back before ending a long session
```

Useful free-form prompts:

- "Use the architect subagent to challenge the plan in T-021 before any code is written."
- "Use the test-engineer subagent to find behaviour in `za.co.screenwise.core.normalise` that no test would catch."
- "T-034's PR has review comments from me. Address them on the same branch, re-run verify and the reviewer, and summarise what changed."
- "Explain what `EngineSnapshot` swap guarantees, citing the tests that prove it." (A good way to audit understanding before a gate.)
