# Screenwise design

This folder is the engineering copy of the design document "SA Profanity Detection Service: Design Document" (19 September 2026), split by topic so a task can cite, and an agent can load, only what it needs. This copy is the source of truth for the build. Change it by PR; change a decision by ADR.

| File | Design sections | Read when |
| --- | --- | --- |
| [01-scope-requirements.md](01-scope-requirements.md) | 1, 2 | Always, once |
| [02-architecture.md](02-architecture.md) | 3 | Always, once |
| [03-api.md](03-api.md) | 4 | API tasks |
| [04-tier1-pipeline.md](04-tier1-pipeline.md) | 5 | Normalisation, matching, vocabulary, similarity, cache |
| [05-ml-layer.md](05-ml-layer.md) | 6 | Phase 3 |
| [06-deep-review.md](06-deep-review.md) | 7 | Phase 2, LLM tier |
| [07-taxonomy.md](07-taxonomy.md) | 8 | Anything touching categories or severity |
| [08-restricted-names.md](08-restricted-names.md) | 9 | Restricted-name tasks |
| [09-policy-profiles.md](09-policy-profiles.md) | 10 | Policy engine |
| [10-data-model.md](10-data-model.md) | 11 | Persistence tasks |
| [11-feedback-admin.md](11-feedback-admin.md) | 12 | Phase 2, admin console |
| [12-measurement.md](12-measurement.md) | 13 | Golden set, metrics, gates |
| [13-privacy-security.md](13-privacy-security.md) | 14 | Security, logging, retention |
| [14-stack-deployment.md](14-stack-deployment.md) | 15 | Build, latency budget, deployment |
| [15-delivery-risks.md](15-delivery-risks.md) | 16, 17 | Planning, open questions |

## Decisions made since the design was written

| Decision | Record |
| --- | --- |
| Maven (not Gradle), group and base package `za.co.screenwise`, two modules | ADR 0001 |
| Admin console is Thymeleaf plus HTMX | ADR 0004 |
| Deep review targets the Anthropic API through Spring AI first, behind an interface | ADR 0005 |
| Real lexicon content is human-owned; agents use synthetic tokens | ADR 0006 |
| Code hosted on GitHub with Actions for CI | `.github/workflows/ci.yml` |
| Walking skeleton (T-010 to T-015) before thickening | ADR 0008 |
| Postgres extensions created at stack start-up and by the first migration; never by hand | ADR 0007, T-006 |
| Compose projects named `prof-dev` and `prof-test`, distinct ports, prefixed container names | ADR 0007 |
