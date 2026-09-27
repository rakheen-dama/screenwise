# Local token issuer

`screenwise-realm.json` is imported by the Keycloak 26 container in `docker-compose.yml` (prof-dev, port 8180) and `docker-compose.test.yml` (prof-test, port 8181) on every start (T-046, ADR 0010). Keycloak runs in dev mode with an in-memory store (`KC_DB: dev-mem`), so the realm always matches this file after a restart; change the file, not the admin console.

- **Clients** (client credentials only): `client-a`, `client-b`, `client-limited` (scopes `screenwise.screen`, `screenwise.read`, `screenwise.appeal`) and `screenwise-ops` (`screenwise.ops`). Scopes are optional: a token carries the ones it asks for. Every client gets `aud: screenwise-api`, and Keycloak puts the client id in `azp`. Secret: `<client id>-local-secret`.
- **Users:** `reviewer`, `editor`, `approver` (password = user name) with realm roles `reviewer`, `lexicon_editor`, and `approver` plus `lexicon_editor`. The realm also defines `legal_editor` and `auditor`, the console's other roles, with no users yet. The console still signs in with its own form login (owner's choice, 2026-09-27); these are ready for OIDC later.
- **Tokens** live 10 hours (`accessTokenLifespan`; Keycloak's default 10-hour session maximum stops a longer value taking effect). The e2e global setup fetches them once per run, so a Playwright session left open longer than that gets 401s; restart it to fetch new tokens.

When the console moves to OIDC, give `screenwise-api-audience` to service-account clients only: a user-facing client with it would issue user tokens that all count as that client's tenant (`azp`).

Every secret and password here is a public test value. This realm must never back a real deployment.
