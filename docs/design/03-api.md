# 4. API design

Two endpoints carry the core flow: `POST /v1/screen` for the synchronous first call, and `POST /v1/decisions/{id}/deep-review` for the optional second call. The client decides whether a REVIEW verdict is worth the second call.

| Endpoint | Purpose |
| --- | --- |
| `POST /v1/screen` | Screen text, return verdict and scores, store the decision |
| `POST /v1/decisions/{id}/deep-review` | Run the LLM tier; `mode=sync` or `mode=async` with a webhook |
| `GET /v1/decisions/{id}` | Fetch a decision and its current state, for polling |
| `POST /v1/decisions/{id}/appeal` | Client reports a user appeal or complaint; feeds the review queue |
| `GET /v1/taxonomy` | Current categories, target groups and severity levels |

**Screen request**

```json
{
  "text": "Masakhane Stokvel Soweto",
  "textType": "GROUP_NAME",
  "policyProfile": "default",
  "clientRef": "grp-88231",
  "localeHint": "zu-ZA"
}
```

**Screen response**

```json
{
  "decisionId": "01JD8...",
  "verdict": "ALLOW",
  "confidence": 0.97,
  "categories": [
    { "category": "PROFANITY", "score": 0.0, "severity": "NONE" },
    { "category": "HATE_SPEECH", "target": "NATIONALITY", "score": 0.02, "severity": "NONE" },
    { "category": "INSULT", "score": 0.0, "severity": "NONE" }
  ],
  "reasonCodes": [],
  "recommendedAction": "NONE",
  "versions": { "lexicon": 412, "model": "ngram-2026.09.1", "policy": 17 }
}
```

Abridged: `categories` continues with one entry for each remaining category, through `RESTRICTED_NAME` (see *Every category is reported*). `docs/api/openapi.yaml` is the full contract.

**Design choices**

- **Verdicts are ALLOW, BLOCK or REVIEW.** REVIEW carries `recommendedAction: DEEP_REVIEW`. The client may instead block, allow provisionally, or queue the item itself. `recommendedAction` is `NONE` for a final verdict, `DEEP_REVIEW` for REVIEW and `HUMAN_REVIEW` for ESCALATED (engineering addition, T-012).
- **Every category is reported** (T-033). `categories` has an entry for every category the profile checks, which is the whole taxonomy: a profile needs thresholds for every category but `RESTRICTED_NAME`, and rule 1 always checks names. A category a signal reached has one entry per target group, at the highest score and severity among its signals; every other category has one entry without a target, at score 0 and severity `NONE`. Entries are in taxonomy order. A decision read back later (fetch, deep review) lists the same categories. If a profile can ever leave a category out, the checked set has to be stored with the decision.
- **Reason codes, not matched terms.** The response says `RESTRICTED_NAME` or `LEXICON_SEVERE`, never the rule or span that fired. Exposing matches teaches evaders what to change. Full evidence is visible only in the admin console.
- **Locale is a hint.** Language detection on short mixed text is unreliable, so the hint may only adjust weights and never skips checks. In Phase 1 it changes nothing (section 5.2, *The locale hint*).
- **No verified-owner claim in Phase 1** (T-033). Section 8 lets a profile skip a restricted name for its verified owner when the request claims it. The request has no claim field yet: the inbox decided (2026-09-27) that the list stays empty and the seam inert until a client needs it. When the field arrives, a claim must be bound to the calling client (a client may claim only names it owns), because any request can select any profile by name (T-043 security review).
- **Idempotency** (ADR 0011). A replay with the same `clientRef` and the same normalised text returns the same decision (same `decisionId`), on any instance and after a restart, and it is stored once. The id is derived from the reference, the text and the versions, so a replay after a lexicon, model or policy change, or with other text, is a new decision. Without `clientRef`, every call is a new decision. Identical text under the same versions always gets the same answer (the engine is deterministic, and results are cached, section 5.5), but each call is its own decision and record.
- **Deep-review response** has the same shape plus a short `rationale` and the verdict `ESCALATED` when the item went to the human queue. A webhook or polling delivers the human outcome.
- **Deep-review rules** (engineering addition, T-012). Only a REVIEW decision can be deep-reviewed; any other is 409, so a restricted-name hit never reaches the LLM. A second call for the same decision returns the stored outcome and queues nothing twice. With no provider configured, or when the provider fails, the answer is ESCALATED. Only `mode=sync` exists until Phase 2.
- **Versioned API and taxonomy.** New categories arrive as additive changes; clients ignore categories they do not know.
- **Errors** use RFC 9457 problem details (engineering addition): 400 for a validation failure; 401 without a valid bearer token (`WWW-Authenticate: Bearer`, or `Bearer error="invalid_token"` when a token was presented and rejected, never saying why); 403 when the token lacks the call's scope (`Bearer error="insufficient_scope"`); 404 for a decision that does not exist or belongs to another client (never 403); 409 for a deep review of a decision that is not REVIEW; 413 for a request body over the cap (8 KB); 429 over the rate limit, with `Retry-After` in seconds; 405 with `Allow` for another method on one of the API's paths (a caller needs a valid token, but no scope, to learn that; HEAD needs what GET needs); 406 when `Accept` does not allow `application/json`, the only type the API answers in; 415 for a body that is not `application/json`; 503 with `Retry-After` when the decision store cannot take or answer the call: screening whose record cannot be queued (the database has been away longer than the queue holds, ADR 0011), a stored decision read while the database is unreachable (never 404), or a deep review whose decision is not yet stored. `detail` names the field or rule, never the value sent.
- **Authentication** (T-036, ADR 0010): an OAuth2 client-credentials access token (JWT) validated by the service against the issuer's key; the client id comes from a claim in the token (`client_id` by default), never the body. Scopes: `screenwise.screen` for screening and deep review, `screenwise.read` for decisions and the taxonomy, `screenwise.appeal` for appeals. The actuator needs `screenwise.ops` except the liveness and readiness probes.
- **Bodies** are JSON only on the API: PUT, PATCH and DELETE form bodies and multipart are parsed nowhere in the service, so nothing reads a body before authentication or past the cap (T-036).
- **Rate limits** (T-036): per client, separately for screening and deep review (which costs LLM spend in Phase 2), as token buckets. They are held per instance, so with N instances a client's effective limit is N times the configured one. A call refused by authentication or scope costs nothing; a call later rejected as invalid (400) does, so probing is not free.
- **OpenAPI** is served at `/v3/api-docs` (and `/v3/api-docs.yaml`), generated from the controllers, with synthetic examples, each call's error answers as problem details, and a relative server URL. The reviewed copy is `docs/api/openapi.yaml`; `e2e/tests/api/openapi.spec.ts` fails when the served document drifts from it, and a task that changes the API commits the new file (T-033). It stays public (T-036): it describes the `/v1` contract and the scopes, nothing a caller could not learn from a 400, and integrators need it before they hold a token.
