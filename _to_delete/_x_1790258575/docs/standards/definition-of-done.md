# Definition of done

A task is done only when every line is true.

- Every acceptance criterion in the task file is ticked, and each tick is backed by a test that fails if the behaviour breaks.
- `./scripts/verify.sh` passes from a clean checkout. No test skipped, no threshold lowered, no warning suppressed without a comment saying why.
- If the task touches a request path, persistence, the console, security or the LLM tier: a Playwright spec in `e2e/` covers it (a pre-written `fixme` removed, or a new spec), and `./scripts/e2e.sh` passes locally and in CI.
- An independent `code-reviewer` run ended in APPROVE, and `security-reviewer` too where the task touches API, auth, persistence, logging, the LLM tier or dependencies.
- Design docs, ADRs and module `CLAUDE.md` files still describe the code truthfully. Any `SKELETON` comment this task completes is removed.
- `docs/plan/PROGRESS.md` has an entry; the task file says `status: done`; follow-up work is written down as proposed tasks, not left in TODO comments.
- The PR is open with the template filled in and CI green.
