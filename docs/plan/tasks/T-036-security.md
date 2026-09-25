---
id: T-036
title: "API security: OAuth2 resource server, tenant isolation, rate limits"
phase: 1
status: todo
owner: agent
model: fable
depends_on: [T-012, T-015]
human_gate: true
design_refs: [docs/design/13-privacy-security.md, docs/standards/security.md]
---

## Goal

Replace the skeleton's static tokens with real authentication, prove isolation, and stop free probing.

## Scope

- Spring Security resource server validating JWTs; `client_id` from a configured claim; scopes for screen, read and appeal. The `e2e` profile runs a tiny embedded token issuer (or signs test JWTs with a checked-in test key) so Playwright can mint tokens for two clients.
- Deny by default; actuator exposure locked down.
- Per-client rate limiting (in-process token bucket first; note the multi-instance limitation) returning 429 with `Retry-After`.
- Request size limits, security headers, no stack traces in responses.
- Decide whether `/v3/api-docs` stays public, and keep the skeleton's 401 problem-details body (`BearerTokenFilter`) when Spring Security's entry point takes over (from T-012).
- Identity provider and claim names need a human answer; raise in the inbox early and build against the test issuer meanwhile.

## Acceptance criteria

- [ ] Unit tests for the security configuration: no token 401, wrong scope 403, claim mapping.
- [ ] Playwright API specs: client A cannot read client B's decision (404, not 403); rate limit trips and recovers; headers present.
- [ ] `security-reviewer` verdict APPROVE recorded in the PR.

## Plan

## Follow-ups
