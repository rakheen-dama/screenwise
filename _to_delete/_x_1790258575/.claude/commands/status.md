---
allowed-tools: Bash(python3 scripts/tasks.py *), Bash(gh pr list *), Bash(awk *), Bash(head *)
description: One-screen status of the build for a human
---

!`python3 scripts/tasks.py status`
!`gh pr list --limit 20 2>/dev/null || echo "gh not available"`
!`awk '/^---$/{f=1} f && /^### \[OPEN\]/{print}' docs/plan/HUMAN-INBOX.md`
!`head -40 docs/plan/PROGRESS.md`

Summarise for a busy human in under 15 lines: where the current phase stands against its exit criteria, PRs waiting for them, inbox questions waiting for them, human-owned tasks on the critical path, and the single most useful thing they could do next.
