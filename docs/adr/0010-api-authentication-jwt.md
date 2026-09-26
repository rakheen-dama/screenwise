# 0010. Client API authentication: locally validated JWTs

- Status: proposed (parts 1 to 4 are built in T-036; part 5 waits for a human's approval before any code)
- Date: 2026-09-26
- Deciders: (owner to confirm; see the T-036 inbox item)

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
4. The test issuer's key pair is generated for each e2e run (`e2e/scripts/keygen.mjs`) and never committed; the `e2e` profile reads only its public half.
5. **Proposed, not built:** option 3. Keys fetched from `jwk-set-uri` with a 2 s connect and read timeout, Nimbus's cache, a fetch at start-up so the first request does not pay for it, the IdP kept out of readiness (an IdP outage must not take down instances that still hold valid keys), and a failed fetch answered 401, never ALLOW. Until a human approves this exception to the hot-path rule, the key is configured as a PEM file (option 2).

## Consequences

- Every call pays an RSA signature check (tens of microseconds), not a network round trip.
- Until part 5 is approved, key rotation is a configuration change and a restart, coordinated with the IdP.
- Rate limits are approximate across instances; a client can get N times its limit.
- Changing IdP, claim names or scope names is configuration. Several issuers (one per client) is not: `client_id` would be unique only per issuer, and the tenant key would become issuer plus client id.

## How we would know this was wrong

- 401s during an IdP key rotation (part 5 is overdue).
- A client that needs its limit enforced exactly across instances.
- An IdP that cannot put a stable client id in a claim.
