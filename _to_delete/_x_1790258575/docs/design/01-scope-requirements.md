# 1. Purpose and scope

This service screens short user-entered text for profanity, hate speech and legally restricted names, tuned for South African languages and culture. It answers synchronously on the first call, and offers a second, deeper review for the cases it cannot settle alone.

The first use case is a group name of up to 100 characters of free text. The design assumes more text types will follow (display names, descriptions, messages), so the text type is an input parameter from day one.

**In scope**

- A synchronous screening API returning category scores and a verdict.
- A deep-review API using an LLM and richer context, called at the client's discretion.
- A restricted-names list for brands, institutions and statutorily protected words.
- An admin console for reviewing stored decisions, and a feedback loop that improves the system from those reviews.
- A taxonomy that extends the AWS Comprehend toxicity categories with South African categories such as xenophobia.

**Out of scope for the first release**

- Images, audio and long-form text.
- Conversation-level context, such as harassment that only shows across several messages.
- User reputation or account-level risk scoring. The client may pass hints, but the service judges the text.

# 2. Requirements and success measures

The headline target is that at least 90% of inputs get a final verdict from the first call, at an agreed error rate. Coverage without an error bound is meaningless, so the two are always stated together.

| Requirement | Proposed target | Notes |
| --- | --- | --- |
| Single-call resolution | 90% or more of inputs get ALLOW or BLOCK | The remainder get REVIEW |
| False-allow rate, severe categories | Under 0.5% of auto-allowed inputs | Measured by random audit, section 13 |
| False-block rate | Under 1% of auto-blocked inputs | Measured by appeals and audit |
| First-call latency | p99 under 50 ms, p50 under 10 ms | All processing in-process, no network hops |
| Deep-review latency | p95 under 3 s synchronous | Async with webhook also offered |
| Languages | All 11 written official languages, plus code-switching and slang | Quality will vary by language at launch |
| Reproducibility | Any past decision can be explained and replayed | Every decision stores its versions and signals |
| Adaptation | Admin lexicon edits live within 5 minutes | Model retraining is periodic |

The numeric targets are proposals to be confirmed (task H-006). They should be set per severity tier: the tolerance for missing a severe racial slur is far lower than for mild profanity.

Three requirements shape the design more than the rest:

1. **Input is unpredictable.** People mix languages, invent spellings and deliberately evade filters. The system must know when it does not know, and say REVIEW.
2. **South African context is the niche.** Generic moderation tools are English-centric and misread local usage. "Coloured" is a standard demographic term here, and an offensive one in the US.
3. **The system must improve from admin review.** Feedback must reach production through fast paths (lexicon, exemplars) and slow paths (retraining), with safety checks on both.
