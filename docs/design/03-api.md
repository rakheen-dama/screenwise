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
    { "category": "HATE_SPEECH", "target": "NATIONALITY", "score": 0.02, "severity": "NONE" }
  ],
  "reasonCodes": [],
  "recommendedAction": "NONE",
  "versions": { "lexicon": 412, "model": "ngram-2026.09.1", "policy": 17 }
}
```

**Design choices**

- **Verdicts are ALLOW, BLOCK or REVIEW.** REVIEW carries `recommendedAction: DEEP_REVIEW`. The client may instead block, allow provisionally, or queue the item itself. `recommendedAction` is `NONE` for a final verdict, `DEEP_REVIEW` for REVIEW and `HUMAN_REVIEW` for ESCALATED (engineering addition, T-012).
- **Reason codes, not matched terms.** The response says `RESTRICTED_NAME` or `LEXICON_SEVERE`, never the rule or span that fired. Exposing matches teaches evaders what to change. Full evidence is visible only in the admin console.
- **Locale is a hint.** Language detection on short mixed text is unreliable, so the hint only adjusts weights and never skips checks.
- **Idempotency.** `clientRef` plus normalised text deduplicates retries. Identical normalised text returns the cached decision, which also guarantees consistent answers.
- **Deep-review response** has the same shape plus a short `rationale` and the verdict `ESCALATED` when the item went to the human queue. A webhook or polling delivers the human outcome.
- **Deep-review rules** (engineering addition, T-012). Only a REVIEW decision can be deep-reviewed; any other is 409, so a restricted-name hit never reaches the LLM. A second call for the same decision returns the stored outcome and queues nothing twice. With no provider configured, or when the provider fails, the answer is ESCALATED. Only `mode=sync` exists until Phase 2.
- **Versioned API and taxonomy.** New categories arrive as additive changes; clients ignore categories they do not know.
- **Errors** use RFC 9457 problem details (engineering addition): 400 for a validation failure, 401 without a valid bearer token, 404 for a decision that does not exist or belongs to another client (never 403), 409 for a deep review of a decision that is not REVIEW. `detail` names the field or rule, never the value sent.
- **Authentication** in the skeleton (T-012) is a static bearer token per client from configuration; the client id always comes from the token, never the body. OAuth2 client credentials replace it in T-036.
- **OpenAPI** is served at `/v3/api-docs`, generated from the controllers, with synthetic examples.
