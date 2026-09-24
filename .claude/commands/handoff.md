---
description: Write a handoff so a fresh session can continue this work
---

Context is getting heavy or the session is ending. Write state back to the repository so nothing depends on this conversation.

1. In the current task file, update `## Plan` with what is done, what remains, and the next concrete step.
2. Add a `PROGRESS.md` entry (newest first): date, task, state of the branch, decisions made and why, traps you hit, the exact command that currently fails if any.
3. Commit and push the branch (work in progress is fine on a task branch; prefix the commit `wip:`).
4. Reply with the one-line instruction the human should give the next session, for example: `/next-task T-021`.
