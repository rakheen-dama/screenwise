---
id: T-046
title: Keycloak 26 in the Compose stacks as the token issuer
phase: 1
status: done
owner: agent
model: opus
depends_on: [T-036]
human_gate: false
design_refs: [docs/adr/0010-api-authentication-jwt.md, docs/standards/security.md, docs/design/03-api.md]
---

## Goal

Owner's request (2026-09-27): "Im not interested in security at this point. If we have to have something then add a keycloak 26.* to the docker-compose. Pre-create client and users." Make the token issuer something that runs itself: Keycloak in `prof-dev` and `prof-test` with a pre-created realm, and the service fetching Keycloak's keys.

## Scope

- Keycloak 26.7.4 (`quay.io/keycloak/keycloak`) in `docker-compose.yml` (port 8180) and `docker-compose.test.yml` (8181), `start-dev` with a realm import; an in-memory store (`dev-mem`), so the realm is re-imported on every start.
- Realm `screenwise` (one file, `keycloak/screenwise-realm.json`): client scopes `screenwise.screen`, `screenwise.read`, `screenwise.appeal`, `screenwise.ops` (optional, so a token asks for what it needs) and an audience scope adding `screenwise-api`; confidential service-account clients `client-a`, `client-b`, `client-limited` (API scopes) and `screenwise-ops` (ops scope) with local-only secrets; users `reviewer`, `editor`, `approver` with realm roles `reviewer`, `lexicon_editor`, `approver` (the console keeps form login: owner's choice). Access tokens live 10 hours (the configured access-token lifespan) (local only).
- The service fetches keys from `screenwise.api.auth.jwk-set-uri` (ADR 0010 part 5, approved by the owner on 2026-09-27): Nimbus source with 2 s connect and read timeouts, a cache refreshed ahead in the background, outage tolerance, a fetch at start-up that warns but never stops start-up, the IdP outside readiness, a failed fetch 401. `public-key-location` stays as the alternative; exactly one of the two.
- Client id from Keycloak's `azp` claim (configuration).
- e2e gets tokens from Keycloak with client credentials (Playwright global setup); `keygen.mjs` and `jwt.mjs` go. Forged-token cases (expired, wrong issuer or audience) stay unit tests; the spec keeps a token signed by another key.
- Docs: ADR 0010 accepted, inbox item answered, runbooks, e2e README, CLAUDE.md rule note.

## Out of scope

- Console login through Keycloak (Phase 2), a production IdP, TLS.

## Acceptance criteria

- [x] Unit tests: a decoder over a JWKS endpoint (JDK `HttpServer` on loopback) accepts a token signed by a published key, refetches for a new key id, refuses (never allows) when the endpoint is down or slower than the timeout; properties refuse both or neither key source.
- [x] `docker compose up --wait` (prof-dev) and `scripts/e2e.sh` start Keycloak with the realm; every e2e spec authenticates with Keycloak-issued tokens and passes.
- [x] `security.spec.ts` still proves 401, 403 by scope (a token asked for with fewer scopes), 429 and recovery, 413 and the actuator lock-down, with Keycloak tokens.
- [x] `./scripts/verify.sh` and `./scripts/e2e.sh` pass.

## Plan

Built as scoped above, in this order: `ApiAuthProperties` takes exactly one of `jwk-set-uri` and `public-key-location`; `security.ApiKeys` builds the decoder (Nimbus `JWKSourceBuilder`: 2 s timeouts, 64 KB cap, scheduled refresh ahead of the 5-minute cache life, outage tolerance, rate-limited refetch for unknown key ids; key-fetch failures become 401; warm-up at start-up that only warns; closed with the context); the realm file and both Compose services; the `e2e` profile (`azp`, host-facing issuer, internal JWKS URL); Playwright global setup fetching tokens; docs. Tests: `ApiKeysTest` over a loopback `HttpServer`, `ApiAuthPropertiesTest`, the existing e2e suite on Keycloak tokens.

## Follow-ups

1. **For T-039 (production issuer):** require `https` for `jwk-set-uri` outside loopback and Compose-internal hosts; plain `http` is accepted everywhere today (security review NIT).
2. **Phase 2 console OIDC:** keep the `screenwise-api-audience` scope on service-account clients only; a user-facing client given it would issue user tokens that all map to that client's tenant via `azp` (security review NIT; noted in `keycloak/README.md`).
3. T-036 follow-ups 5 (JWKS) and 7 (several keys) are resolved here: keys come from Keycloak's JWKS, and rotation needs no configuration.
