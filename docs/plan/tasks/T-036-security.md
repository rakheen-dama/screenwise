---
id: T-036
title: "API security: OAuth2 resource server, actuator lock-down, rate limits, size cap"
phase: 1
status: done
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

- [x] Unit tests for the security components called directly: no token 401, expired token, wrong issuer or audience, wrong scope 403, claim mapping, the rate limiter's bucket arithmetic.
- [x] `e2e/tests/api/security.spec.ts`: client A cannot read client B's decision (404, not 403; the case moves here from `screen.spec.ts` or stays and is cited); the rate limit trips with 429 and `Retry-After` and recovers; security headers present; an oversized body is 413; `/actuator/info` needs authentication while the probes do not.
- [x] `security-reviewer` verdict APPROVE recorded in the PR; the human gate is the identity-provider answer plus review. (APPROVE in round 2, in PR #42. The inbox item was answered on 2026-09-27: Keycloak as issuer, JWKS validation, ADR 0010 accepted; T-046 built it. Ticked at the Phase 1 gate, T-040.)
- [x] Every `SKELETON` marker naming T-036 is removed; `docs/design/03-api.md` and `docs/api/openapi.yaml` (if T-033 has landed) match; `./scripts/verify.sh` and `./scripts/e2e.sh` pass.

## Plan

Human questions (identity provider, claim names, scope names, first client's credentials, production rate limits, management port) are in the inbox; everything below builds against a per-run test key and uses configurable names with RFC 9068 defaults, so the answers are configuration. Revised after the `architect` review (PROCEED_WITH_CHANGES; all changes taken, one narrowed as below).

1. **Token validation** (`security.ApiAuthProperties`, `screenwise.api.auth.*`, validated when bound; `security.ApiTokens` builds the decoder): `issuer`, `audience` and `public-key-location` required, else start-up fails (as without a datasource); `client-id-claim` (default `client_id`, RFC 9068) and `authorities-claim` (default `scope`; Entra's `roles` is configuration). A `NimbusJwtDecoder` over the RSA public key (read with Spring's `RsaKeyConverters`), with Spring's timestamp and issuer validators, an audience validator and a validator requiring a non-blank client-id claim. Boot's `spring.security.oauth2.resourceserver.*` is not used: it makes audience optional and its wiring is testable only by starting the app.
2. **No JWKS fetching in this task.** A `jwk-set-uri` would make the request path wait on the network when keys rotate or the cache expires, against the architecture rule "the screening hot path never waits on the database or the network". ADR 0010 (Proposed) records the JWT design and proposes JWKS as a bounded, cached exception (timeouts, warm-up, IdP outside readiness, failure is 401); it needs a human's approval before that code. Until then the IdP's signing key is configured as a PEM file and rotated by configuration.
3. **Principal and client id:** Spring's `JwtAuthenticationConverter` with the principal claim and authorities claim set; a plain `ClientIdFilter` stores `ClientId` as the request attribute controllers already take (401 if absent, fail closed).
4. **Routes** (`security.ApiAccess`, first-match on method and path, unknown denied): `POST /v1/screen` and `POST /v1/decisions/*/deep-review` need `screenwise.screen`; `GET /v1/decisions/*` and `GET /v1/taxonomy` need `screenwise.read`; `POST /v1/decisions/*/appeal` needs `screenwise.appeal` (T-035); `GET /actuator/health/liveness` and `/readiness` open; every other `/actuator/**` path, whatever is exposed, needs `screenwise.ops` (aggregate `/actuator/health` included); `GET /v3/api-docs**` open.
5. **Errors keep their shape:** 401 problem body as today, `WWW-Authenticate: Bearer` without a token and `Bearer error="invalid_token"` with a rejected one (never `error_description`); 403 problem with `Bearer error="insufficient_scope"`. Tenancy stays 404.
6. **Filters after Spring Security**, plain servlet filters on `/v1/*` with explicit registration orders, unit-tested with a populated `SecurityContextHolder`: `ClientIdFilter`, then `RateLimitFilter`, then `RequestSizeFilter`. Requests the chain refuses never reach them, so 401 and 403 cost no tokens and an anonymous caller learns nothing of the size cap.
7. **Rate limits** (`security.RateLimiter` over `TokenBucket`): `screen` and `deep-review` limits (`capacity`, `per-second`) with per-client overrides; map capped (10,000 buckets) with full buckets evicted, which loses nothing; 429 problem with `Retry-After` in whole seconds. Per instance: effective limit is instances × configured (documented). Concurrency test on virtual threads.
8. **Body size cap** (`screenwise.api.max-request-size`, 8 KB): `Content-Length` over the cap is 413 at once; otherwise the input stream counts and throws `RequestTooLargeException` past the cap, which `ProblemDetailsAdvice` answers 413. Nothing buffered.
9. **Readiness cache** (done): the extension check is reused for 5 s.
10. **API docs stay public**, recorded in `03-api.md`; the bearer scheme gains `bearerFormat: JWT` and the scopes.
11. **e2e:** `e2e/scripts/keygen.mjs` writes a fresh RSA pair to `e2e/.jwt/` (git-ignored, outside the Docker context, and not under `e2e/output/`, which CI uploads as an artefact) each `scripts/e2e.sh` run; compose mounts the public half; `e2e/scripts/jwt.mjs` mints RS256 tokens with Node's `crypto` for `fixtures.ts` and `p99.mjs` (`CLIENTS.a`, `.b`, `.ops`, `.limited`); the `e2e` profile gives `client-limited` a bucket of 2 at 1 per second. New `security.spec.ts`; `smoke`, `import`, `reload` and `redaction` specs use the ops token for the actuator.
12. **Removed:** `ApiClientProperties`, `BearerTokenFilter`, the static clients in `application-e2e.yml`, the three `SKELETON` markers.

Tests (unit): `ApiAuthPropertiesTest`, `ApiTokensTest` (valid, expired, not yet valid, wrong issuer, wrong audience, missing or blank client claim, wrong key, scopes from either claim), `ApiAccessTest`, entry point and denied handler (`ApiProblemsTest`), `ApiFiltersTest` (client id and rate-limit filters), `RateLimiterTest` (+ `TokenBucketTest`, done), `RequestSizeFilterTest`, `ProblemDetailsAdvice` 413.

## Follow-ups

1. **Read and appeal rate limits.** Only screening and deep review are limited; `GET /v1/decisions/{id}` queries the database on a miss and is unlimited, and appeal (T-035) will need a limit when it lands. Add a `read` kind to `RateLimiter` then.
2. **Stricter token type once the IdP is chosen.** Tokens typed `JWT`, `at+jwt` or untyped are accepted; with a known IdP, require its access-token type (RFC 9068 `at+jwt` where it can) so an ID token with the same issuer and audience cannot stand in for an access token. The audience check is the only guard today.
3. **Token lifetime cap.** No upper bound on `exp - iat` and no check for a future `iat`; both are the issuer's to set. Revisit with the IdP answer.
4. **For T-039:** a separate management port or a changed `management.endpoints.web.base-path` moves the actuator off `/actuator/**`; the API chain's matcher and `ApiAccess` must move with it (it fails closed, but the probes would break). Lower `server.tomcat.max-swallow-size` (2 MB) too.
5. **JWKS key fetching** (ADR 0010 part 5, inbox item 7) once approved.
6. **Timing of another tenant's pending decision** (T-012 follow-up 9): a 404 for another client's pending decision skips the database. The security review agrees it is acceptable (it needs the other tenant's 122-bit random id, inside the writer's batch window, and reveals no content); to remove it, fall through to the repository on a pending mismatch.
7. **Several configured keys** (from the PR review): with one key, rotation means 401s for the switch-over (`operations.md`). If ADR 0010 part 5 is not approved, accept a list of public keys (a local `JWKSet`, no network) so the next key can be deployed before the IdP switches.
