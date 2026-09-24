---
id: T-026
title: API security: OAuth2 resource server, tenant isolation, rate limits
phase: 1
status: todo
owner: agent
model: fable
depends_on: [T-023]
human_gate: true
design_refs: [docs/design/13-privacy-security.md, docs/standards/security.md]
---

## Goal

Only authenticated clients can call the API, each sees only its own data, and nobody can probe it freely.

## Scope

- Spring Security resource server validating JWTs; `client_id` taken from a configured claim; scopes for screen, read and appeal.
- Deny by default; actuator exposure locked down.
- Per-client rate limiting (in-process token bucket first; note the multi-instance limitation).
- Request size limits; security headers; no stack traces in responses.
- Identity provider choice and token claim names need a human answer; raise them in the inbox early and build against a test issuer meanwhile.

## Acceptance criteria

- [ ] Tests: no token 401, wrong scope 403, client A cannot read client B's decision (404, not 403).
- [ ] Rate limit returns 429 with `Retry-After`; limits are configuration.
- [ ] `security-reviewer` verdict APPROVE recorded in the PR.

## Plan

## Follow-ups
