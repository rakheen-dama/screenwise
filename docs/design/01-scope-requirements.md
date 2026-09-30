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
| False-allow rate | Per severity tier, below | Measured by random audit, section 13 |
| False-block rate | Per severity tier, below | Measured by appeals and audit |
| Escalated items | Resolved by a human within 24 hours | The client has allowed the name provisionally meanwhile |
| First-call latency | p99 under 50 ms, p50 under 10 ms | All processing in-process, no network hops |
| Deep-review latency | p95 under 3 s synchronous | Async with webhook also offered |
| Capacity | 10 requests/s sustained and 50 requests/s for a minute on the first call, with the latency targets above still met; about 1,000 deep reviews a day | Assumptions, below |
| Languages | All 11 written official languages, plus code-switching and slang | Quality will vary by language at launch |
| Reproducibility | Any past decision can be explained and replayed | Every decision stores its versions and signals |
| Adaptation | Admin lexicon edits live within 5 minutes | Model retraining is periodic |

The error limits are set per severity tier, because missing a severe racial slur costs far more than missing mild profanity.

| Tier | False-allow limit (share of auto-ALLOWs) | False-block limit (share of auto-BLOCKs) | Reasoning |
| --- | --- | --- | --- |
| SEVERE | Under 0.1% | Up to 5% | Letting one through is the worst outcome; blocking a borderline name is acceptable (fuzzy matching is on) |
| HIGH | Under 0.5% | Under 2% | Clearly offensive, but not legally dangerous |
| MEDIUM | Under 2% | Under 1% | Ambiguous, and wrongly blocking identity or reclaimed terms costs users more |
| LOW | No limit (allowed by design) | Under 0.5% | Blocking mild slang would make the service unusable |

**Status (2026-09-25):** these are assumptions, not measured commitments. The owner asked for reasonable values (H-006), and Claude set them. Revisit after four weeks of live audit data, or earlier if H-005's golden-set baseline shows a limit cannot be met at 90% resolution. That would trade resolution against a limit, and the owner decides which gives.

**Volume (assumption, 2026-09-25).** The owner expects about 1,000 requests a day at launch and asked for a reasonable peak. On average that is about 0.01 requests a second. Group names are created in bursts: evenings, month-end and campaign days, and a client may backfill existing names in bulk. So the assumptions are:

- **Busiest hour:** about 10 times the hourly average, roughly 400 requests in an hour.
- **Growth:** ten times the launch volume within the first year, about 10,000 requests a day.
- **Capacity target:** 10 requests a second sustained, and 50 a second for a minute (a client's bulk backfill). This is several hundred times the expected peak hour. One small instance meets it: under this profile on prof-test, CI's runner answered 4,800 distinct names with no failures, p50 2.5 to 4.1 ms and p99 7.2 to 7.7 ms (T-038; `docs/design/14-stack-deployment.md`, limits in `perf/thresholds.json`).
- **Deep review:** at most 10% of calls reach REVIEW, so about 100 deep reviews a day at launch and 1,000 a day at the first-year volume. That sizes the LLM budget, and it caps the human queue at about 25 escalations a day for each of the four reviewers, even if every review escalates.

Revisit when real traffic shows a different shape, or before any client runs a bulk backfill.

How the numbers are read:

- **Provisionally allowed REVIEW items** do not count toward the false-allow limits. Clients allow them provisionally while they wait (owner's answer), so their exposure is bounded by the 24-hour escalation target instead. A SEVERE term that reaches REVIEW rather than BLOCK is still a policy defect, and the golden set flags it.
- **Proving a small limit takes volume.** At about 1,000 requests a day, zero misses in N audited auto-ALLOWs only shows the rate is below about 3/N (95% confidence). The design's 200 audits a week prove "under 0.5%" in about three weeks, and "under 0.1%" in about fifteen. Until then, the SEVERE limit rests mainly on the golden set's seeded severe cases.

Three requirements shape the design more than the rest:

1. **Input is unpredictable.** People mix languages, invent spellings and deliberately evade filters. The system must know when it does not know, and say REVIEW.
2. **South African context is the niche.** Generic moderation tools are English-centric and misread local usage. "Coloured" is a standard demographic term here, and an offensive one in the US.
3. **The system must improve from admin review.** Feedback must reach production through fast paths (lexicon, exemplars) and slow paths (retraining), with safety checks on both.
