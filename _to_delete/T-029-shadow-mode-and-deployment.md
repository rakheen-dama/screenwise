---
id: T-029
title: Shadow mode, container image and runtime configuration
phase: 1
status: todo
owner: agent
model: opus
depends_on: [T-026, T-027]
human_gate: true
design_refs: [docs/design/14-stack-deployment.md, docs/design/15-delivery-risks.md]
---

## Goal

Something a first client can call in shadow mode, deployed the same way every time.

## Scope

- OCI image through `spring-boot:build-image` or a slim Dockerfile; non-root; health, readiness and liveness probes; graceful shutdown.
- Configuration reference: every property, environment variable, default and safe range.
- Shadow-mode notes for clients: call, ignore the verdict, how results are compared later.
- `docs/runbook/deploy.md` and `docs/runbook/operations.md`: start-up, reload, rollback of lexicon and policy versions, what to do when readiness fails.
- Hosting target is a human decision; raise it in the inbox if unanswered.

## Acceptance criteria

- [ ] Image builds in CI; a Compose file starts app plus database and a smoke test passes against it.
- [ ] Runbooks reviewed by a human (this is the gate).

## Plan

## Follow-ups
