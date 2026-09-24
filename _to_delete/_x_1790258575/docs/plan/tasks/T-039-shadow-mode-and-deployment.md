---
id: T-039
title: Shadow mode, container image and runtime configuration
phase: 1
status: todo
owner: agent
model: opus
depends_on: [T-036, T-037]
human_gate: true
design_refs: [docs/design/14-stack-deployment.md, docs/design/15-delivery-risks.md]
---

## Goal

Something a first client can call in shadow mode, deployed the same way every time.

## Scope

- Production hardening of the `Dockerfile` from T-014: image scanning, SBOM, pinned digests, resource limits; health, readiness and liveness probes documented.
- Configuration reference: every property, environment variable, default and safe range.
- Shadow-mode notes for clients: call, ignore the verdict, how results are compared later.
- `docs/runbook/deploy.md` and `docs/runbook/operations.md`: start-up, reload, rollback of lexicon and policy versions, what to do when readiness fails.
- Hosting target is a human decision; raise it in the inbox if unanswered.

## Acceptance criteria

- [ ] Image builds in CI; a `docker-compose.staging.yml` (`prof-staging`) starts the stack with production-like settings and the e2e suite passes against it with `E2E_BASE_URL` pointed at it.
- [ ] Runbooks reviewed by a human (this is the gate).

## Plan

## Follow-ups
