# 0010. Client API authentication: locally validated JWTs

- Status: accepted (parts 1 to 4 built in T-036; part 5 approved by the owner on 2026-09-27 and built in T-046, with Keycloak as the issuer in prof-dev and prof-test)
- Date: 2026-09-26
- Deciders: owner (2026-09-27)

## Context

The skeleton (T-012) authenticated API clients with static bearer tokens from configuration. The design (section 14) and the security standard ask for OAuth2 client credentials. The identity provider is not chosen yet (inbox, T-036). Two architecture rules constrain the choice: the screening hot path never waits on the database or the network, and a client never sees another client's decisions, which makes the client id in the token the tenant key.

## Options considered

1. **Token introspection (RFC 7662).** The IdP is asked about every token. One network round trip per call on the hot path: ruled out by the architecture rule.
2. **JWTs validated locally against a configured public key.** No network at all; the key is rotated by changing configuration and restarting, which is an outage if the IdP rotates first.
3. **JWTs validated locally against keys fetched from the IdP's JWKS endpoint, cached.** The usual production setup. The request path waits on the network only when the cache is cold, expired or meets an unknown key id (rotation), bounded by timeouts.

## Decision

1. API calls carry an OAuth2 client-credentials access token (JWT, RS256 only, so `none`, HMAC and other algorithms are refused). The service validates it locally: signature, expiry required, validity window, issuer, audience, token type (`JWT`, RFC 9068's `at+jwt`, or none), and a non-blank client-id claim (`client_id` by default, RFC 9068; configurable, as is the scopes claim). `security.ApiTokens` builds the decoder from `screenwise.api.auth.*`, and the service does not start without an issuer, an audience and a key.
2. Scopes: `screenwise.screen` (screening and deep review), `screenwise.read` (decisions, taxonomy), `screenwise.appeal` (appeals), `screenwise.ops` (every actuator path except the liveness and readiness probes). `security.ApiAccess` is the route table; unknown routes are denied. A token without the scope is 403; a missing or rejected token is 401. Another client's decision stays 404.
3. Rate limits are token buckets per client and per kind of call (screening, deep review), in memory, per instance: with N instances a client's effective limit is N times the configured one. A shared limiter (the database or a cache) would put the network on the hot path.
4. In prof-dev and prof-test the issuer is Keycloak 26 with a realm imported from `keycloak/screenwise-realm.json` (T-046): pre-created clients with public local-only secrets, no signing key in the repository.
5. Option 3, an accepted exception to the hot-path rule (owner, 2026-09-27; `security.ApiKeys`, T-046): keys fetched from `jwk-set-uri` with a 2 s connect and read timeout, Nimbus's cache refreshed ahead of expiry in the background and kept through an issuer outage, fetches for unknown key ids rate limited, a fetch at start-up so the first request does not pay for it (a failure only warns), the IdP kept out of readiness (an outage must not take down instances that still hold valid keys), and a failed fetch answered 401, never ALLOW. The request path waits on the issuer only for a key id it has not seen. A PEM `public-key-location` (option 2) remains the alternative.

## Consequences

- Every call pays an RSA signature check (tens of microseconds), not a network round trip.
- Key rotation needs nothing from us when the IdP publishes the next key ahead of using it; with a PEM key it is a configuration change and a restart.
- Rate limits are approximate across instances; a client can get N times its limit.
- Changing IdP, claim names or scope names is configuration. Several issuers (one per client) is not: `client_id` would be unique only per issuer, and the tenant key would become issuer plus client id.

## How we would know this was wrong

- 401s during an IdP key rotation, or requests waiting on the issuer outside rotations.
- A client that needs its limit enforced exactly across instances.
- An IdP that cannot put a stable client id in a claim.
