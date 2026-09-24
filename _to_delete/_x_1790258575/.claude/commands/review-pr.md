---
allowed-tools: Bash(gh pr view *)
description: Independent review of a pull request using the reviewer subagents
argument-hint: "<PR number>"
model: fable
---

Review pull request `$ARGUMENTS`.

!`gh pr view $ARGUMENTS --json title,headRefName,body,files --jq '{title, branch: .headRefName, files: [.files[].path]}'`

1. Check out the PR branch in a way that does not disturb other work (`gh pr checkout $ARGUMENTS`).
2. Identify the task id from the branch or title and read the task file.
3. Run `./scripts/verify.sh`.
4. Run the `code-reviewer` subagent on `git diff origin/main...HEAD`. Run `security-reviewer` as well when the change touches API, auth, persistence, logging, the LLM tier, the admin console or dependencies.
5. Post one consolidated review with `gh pr comment $ARGUMENTS --body-file <file>`: verdict, blockers, should-fix, nits, and what was checked. Do not edit the code and do not merge.
