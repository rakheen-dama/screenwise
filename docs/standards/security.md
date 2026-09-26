# Security and privacy standard

Read with `docs/design/13-privacy-security.md`.

- **Authentication:** OAuth2 client credentials for API clients; the admin console uses an OIDC login with roles `reviewer`, `lexicon_editor`, `legal_editor`, `approver`, `auditor`. Deny by default; every route has an explicit rule.
- **Tenant isolation:** `client_id` comes from the token, never from the request body. Every repository method on tenant data takes it as a parameter. Integration tests prove cross-tenant reads fail. Exception: the admin console is operator-scoped (T-013; see the human inbox). Its queue reads span clients, and its writes copy `client_id` from the row they act on, never from the request.
- **Input:** cap request size, cap text at the configured maximum in code points, reject control characters that are not handled by normalisation. Validate before any work is done.
- **Output:** reason codes only. Never return matched terms, rules, lexicon ids, or internal scores beyond the documented response.
- **Logging:** screened text, normalised text and matched terms are never logged at INFO or above, never placed in metric labels or span attributes. Use the decision id. A redaction test enforces this.
- **Storage:** `decision.original_text` follows the retention rule; after retention it is replaced by a salted hash. New personal-data columns need an inbox question first.
- **LLM tier:** user text is data inside a delimited field; output is schema-validated; timeouts and circuit breaking are mandatory; failure returns ESCALATED. Keys come from the environment. Restricted-name hits never reach the LLM.
- **Admin console:** CSRF protection on every state-changing request including HTMX calls, output encoding left to Thymeleaf, two-person approval for lexicon and restricted-name activation (an entry is added as a DRAFT with its creator recorded, and the store refuses activation by that same user; only `approver` routes activate or reject), append-only audit log. Console passwords must be bcrypt, argon2, pbkdf2 or scrypt; `{noop}` only in `e2e`. The console sends a strict Content-Security-Policy.
- **Data import:** the file import (`docs/runbook/import.md`) is the second way lexicon and restricted-name rows become ACTIVE, with no console approval (`approved_by` is null). Its two-person approval is the data PR: a named human reviews it (ADR 0006, amended), and operators import only from a merged `main` commit, giving `--operator` and `--revision` (required for a real run), which the audit row records with a digest of the files. The command refuses rows marked `unreviewed` and never overwrites a row the console owns. It refuses the `e2e` profile outside prof-test, like the service.
- **Secrets:** none in the repository, test fixtures included. `.env` is git-ignored and agents cannot read it.
- **Dependencies:** Dependabot and CI scanning stay on. A new dependency needs a maintained upstream and a compatible licence.
- **Abuse resistance:** per-client rate limits, monitoring for bursts of near-identical inputs, no timing or error differences that reveal which rule fired.
