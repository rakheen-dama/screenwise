# 14. Privacy, security and compliance

Group names often contain personal names, so stored decisions are personal information under POPIA and need a defined purpose, retention period and access controls. This section is a design input, not legal advice; the information officer should confirm the approach.

| Topic | Design position |
| --- | --- |
| Purpose | Text is processed and stored only for moderation, audit and improving moderation accuracy |
| Retention | Original text kept for a fixed period (proposed 12 months), then replaced by a salted hash (HMAC-SHA256 keyed by a deployment secret); signals, verdicts and `normalised_text` are kept for metrics (owner, 2026-09-25). This removes the exact typed form only: `normalised_text` stays readable in the same row, so a retained decision is still personal information, and backups, WAL archives and replicas hold the original until they age out. The job ships off until the information officer confirms the period, and has no default period. An appeal's free-text reason (T-035) is personal information too: the same job clears it once the appeal is older than the period, while the queue item and the reviewer's verdict stay |
| Exemplars and training data | Reviewed items kept longer only where needed; personal names masked where they add no signal |
| Cross-border transfer | Sending text to an offshore LLM is a transfer under POPIA section 72; needs a compliant provider agreement or an in-region model |
| LLM provider terms | No training on submitted data; zero or short retention at the provider |
| Client isolation | Every row carries `client_id`; clients never see each other's decisions; exemplar sharing across clients is opt-in |
| Access control | Roles: reviewer, lexicon editor, legal editor, approver, auditor. The lexicon itself is sensitive and is not exposed by any client API |
| Audit | Append-only log of lexicon, policy, model and review actions |
| API security | OAuth2 client credentials (JWTs validated locally, ADR 0010), per-client rate limits held per instance, request size cap, TLS only |

**Abuse of the service itself.** An attacker can probe the screen endpoint to map what passes. Rate limits, the absence of matched terms in responses, and monitoring for bursts of near-identical inputs from one client reduce this.

**Statutory reporting.** Some content, such as credible threats, may create duties for the client platform. The service flags such items with a reason code; what the client must do with them is the client's legal question.
