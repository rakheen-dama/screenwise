---
id: H-001
title: Create the GitHub repository, protections and secrets (Day 0)
phase: 0
status: done
owner: human
depends_on: []
---

## Goal

Give the agents a safe place to work. Follow "Day 0" in `docs/guides/HUMAN-AI-PLAYBOOK.md`.

## Checklist

- [ ] Install JDK 25, Maven 3.9+, Docker, `git`, `gh`, Claude Code; confirm your plan gives Claude Code access to Fable and Opus.
- [ ] `git init`, first commit, private GitHub repository, push `main`.
- [x] Branch protection on `main`: PRs only, CI check `build` required, no force-push. (2026-09-25: repository ruleset `main`, which also requires `e2e` and blocks deletion; no bypass.)
- [ ] Decide autonomy level (1 = you merge, 2 = agents merge after green CI and clean review) and whether to require a human approval on PRs.
- [ ] Optional: `/install-github-app` and secret `ANTHROPIC_API_KEY` for the PR review workflow.
- [ ] Put your GitHub handle in `.github/CODEOWNERS`.
- [ ] Mark this task done: `python3 scripts/tasks.py set H-001 done`, commit to `main` before protection is switched on, or by PR.
