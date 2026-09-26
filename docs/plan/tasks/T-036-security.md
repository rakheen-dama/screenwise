---
id: T-036
title: "API security: OAuth2 resource server, actuator lock-down, rate limits, size cap"
phase: 1
status: in_progress
owner: agent
model: fable
depends_on: [T-015]
human_gate: true
design_refs: [docs/design/13-privacy-security.md, docs/standards/security.md, docs/design/03-api.md]
---

## Goal

Replace the skeleton's static tokens with real authentication, keep the isolation proofs, lock down what is not the client API, and stop free probing.

## Scope

**Delivered by the skeleton (T-012, T-013):** `ApiClientProperties` and `BearerTokenFilter` (static tokens, SHA-256 digests compared in constant time, 401 problem details with `WWW-Authenticate: Bearer`, none configured by default); `TestProfileGuard` (the `e2e` profile with its committed credentials starts only on prof-test); two filter chains, the console deny-by-default with CSRF and a strict CSP; Spring Security headers on the API; fixed problem details, no stack traces; the text cap in code points; the cross-tenant proof in `screen.spec.ts` (client B reads client A's decision: 404), which is a Phase 1 exit criterion.

**Remaining:**

- Spring Security resource server (`spring-boot-starter-oauth2-resource-server`, Boot BOM) validating JWTs; `client_id` from a configured claim; scopes for screen, read and appeal (name the appeal scope now; T-035 uses it). The `e2e` profile signs test JWTs with a checked-in test key that `TestProfileGuard` already confines to prof-test; `e2e/tests/fixtures.ts` mints tokens for `client-a` and `client-b`. `ApiClientProperties` and `BearerTokenFilter` go.
- Keep the 401 body and header shape when Spring Security's entry point takes over (from T-012 follow-up 4).
- Decide whether `/v3/api-docs` stays public, and record it in `03-api.md` (from T-012 follow-up 4).
- Actuator: liveness and readiness stay open for the orchestrator and the compose health check; `info`, `prometheus` (both the text and the OpenMetrics format, which carries trace-id exemplars; from T-037 follow-up 5) and everything else need authentication (from T-011 follow-up 1: `info` shows the lexicon version). Cache the readiness result for a few seconds so every probe does not query `pg_extension` (from T-006 follow-up). Update `smoke.spec.ts` and any spec T-037 added.
- Per-client rate limits, separately for `/v1/screen` and for deep review, which costs LLM spend in Phase 2 (from T-012 follow-up 9): an in-process token bucket, hand-rolled (a library needs a line in the PR); 429 with `Retry-After`; the multi-instance limitation documented.
- Request body size cap (413 problem details) (from T-012 follow-up 4).
- Timing: a 404 for another tenant's pending decision skips the database, so its timing differs from a stored one's (T-012 follow-up 9). Acceptable, since it needs the other tenant's UUID; say so in the security review.
- Identity provider, claim names and how the first shadow client gets credentials are human decisions: raise them in the inbox at the start and build against the test issuer meanwhile.

## Out of scope

- Console login (form login stays; OIDC, login throttling and the session cap are Phase 2, see T-039 for the shadow-mode consequence), TLS and forward headers (T-039).

## Acceptance criteria

- [ ] Unit tests for the security components called directly: no token 401, expired token, wrong issuer or audience, wrong scope 403, claim mapping, the rate limiter's bucket arithmetic.
- [ ] `e2e/tests/api/security.spec.ts`: client A cannot read client B's decision (404, not 403; the case moves here from `screen.spec.ts` or stays and is cited); the rate limit trips with 429 and `Retry-After` and recovers; security headers present; an oversized body is 413; `/actuator/info` needs authentication while the probes do not.
- [ ] `security-reviewer` verdict APPROVE recorded in the PR; the human gate is the identity-provider answer plus review.
- [ ] Every `SKELETON` marker naming T-036 is removed; `docs/design/03-api.md` and `docs/api/openapi.yaml` (if T-033 has landed) match; `./scripts/verify.sh` and `./scripts/e2e.sh` pass.

## Plan

## Follow-ups
