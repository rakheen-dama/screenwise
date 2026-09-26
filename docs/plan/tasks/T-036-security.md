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

Human questions (identity provider, claim names, scope names, first client's credentials, production rate limits) go to the inbox first; everything below builds against a test issuer and uses configurable names with RFC 9068 defaults, so the answers are configuration, not code.

1. **Token validation, our own factory over Spring's pieces** (`security.ApiTokens`, bound from `screenwise.api.auth.*`): `issuer` and `audience` required together, key from exactly one of `jwk-set-uri` or `public-key-location`, `client-id-claim` (default `client_id`, RFC 9068). Builds a `NimbusJwtDecoder` with validators: timestamps (default skew), issuer, audience, client-id claim present and non-blank. Unconfigured: a decoder that rejects every token and a start-up WARN, so the default stays "every `/v1` call is 401" as today. Why not Boot's `spring.security.oauth2.resourceserver.*`: Boot makes audience optional and the rules would be untestable as our component; the factory is small and uses Spring's decoder and validators.
2. **Principal:** a `Converter<Jwt, JwtAuthenticationToken>` naming the principal by the client-id claim and taking scopes from `scope`/`scp` as `SCOPE_*`. A filter after authentication stores `ClientId` as the request attribute controllers already take, so controllers and their tests do not change.
3. **Routes** (`security.ApiAccess`, a first-match table like `ConsoleAccess`, unknown paths denied): `POST /v1/screen` and `POST /v1/decisions/*/deep-review` need `screenwise.screen`; `GET /v1/decisions/*` and `GET /v1/taxonomy` need `screenwise.read`; `POST /v1/decisions/*/appeal` needs `screenwise.appeal` (named now, used by T-035); `/actuator/health/liveness` and `/readiness` open; every other actuator path, `prometheus` in any format included, needs `screenwise.ops` (an operator's or scraper's client-credentials token; Prometheus supports OAuth2); `/v3/api-docs**` open.
4. **Errors keep their shape:** an entry point writing today's 401 body with `WWW-Authenticate: Bearer` (no `error_description`, which would echo decoder messages); an access-denied handler writing a 403 problem with `WWW-Authenticate: Bearer error="insufficient_scope"`. Tenancy stays 404.
5. **Rate limits** (`security.RateLimiter`, hand-rolled token bucket per client per limit, injectable nano clock): `screen` and `deep-review` limits, each `capacity` and `per-second`, with per-client overrides; a filter after authorisation answers 429 problem details with `Retry-After` (whole seconds, at least 1). Per instance: the effective limit is instances × configured, documented. Buckets live in a map bounded by the clients the issuer names.
6. **Body size cap** (`screenwise.api.max-request-size`, default 8 KB, well above 100 code points JSON-escaped plus the other fields): a filter after authentication refuses a `Content-Length` over the cap and reads a body without one only up to the cap, then replays it; 413 problem details.
7. **Readiness cache:** `DbExtensionsHealthIndicator` reuses its result for 5 s (clock-injected), so probes do not query `pg_extension` every time.
8. **API docs stay public**, recorded in `03-api.md`: the document describes the `/v1` contract with synthetic examples and nothing a caller could not learn from a 400. The bearer scheme gains `bearerFormat: JWT` and the scopes in its description.
9. **e2e:** a checked-in RSA test key pair under `e2e/fixtures/jwt/`, the public half read by the `e2e` profile (`TestProfileGuard` already confines it to prof-test), the private half used by `fixtures.ts` to mint RS256 tokens with Node's `crypto` (no new npm dependency); `CLIENTS.a.token` becomes a minted JWT so other specs change little; `p99.mjs` mints too. The `e2e` profile gives `client-limited` a tiny bucket so the spec can trip and recover the limit without slowing other specs. New `security.spec.ts`; `smoke.spec.ts` authenticates for `info`.
10. **Removed:** `ApiClientProperties`, `BearerTokenFilter`, the static clients in `application-e2e.yml`, and the three `SKELETON` markers.

Tests (unit, components called directly): `ApiTokensTest` (valid, expired, not yet valid, wrong issuer, wrong audience, missing or blank client claim, wrong key, unconfigured, bad configuration fails start-up), `ApiAccessTest` (route table and scopes), the entry point and denied handler bodies and headers, `RateLimiterTest` (bucket arithmetic, refill, cap, `Retry-After`, overrides, per client), the size filter (length over cap, chunked over cap, replay under cap), the readiness cache.

Risks: the Spring Security filter order (which filter runs after which) is only proven end to end, so `security.spec.ts` covers each status; a private key in the repository, acceptable only because the `e2e` profile cannot start outside prof-test and the key signs nothing else (named `test-only` in its file name and README).

## Follow-ups
