# 12. Feedback loop and admin console (Phase 2)

Admins review a prioritised queue of stored decisions, and their outcomes flow back through three paths of different speed: lexicon edits in minutes, exemplars instantly, and model retraining periodically. Every path passes a replay check before it affects live traffic. The console is Thymeleaf plus HTMX (ADR 0004).

```mermaid
flowchart LR
  D[Stored decisions] --> Q[Prioritised review queue]
  Q --> H[Admin review]
  H --> X[Exemplar store]
  H --> L[Lexicon and exception edits]
  H --> T[Training labels]
  L --> R[Replay and diff]
  T --> M[Retrain and calibrate]
  M --> R
  R --> P[Promote to production]
  X --> P
```

## 12.1 What enters the queue

| Source | Why it matters | Suggested share of reviewer time |
| --- | --- | --- |
| LLM escalations | Needs a decision now; the client is waiting | First, always |
| Appeals and user reports | Direct evidence of false blocks and false allows | High |
| Tier disagreement | Tier 1 allowed but the LLM blocked, or the reverse | High |
| Uncertainty sampling | Scores near a threshold teach the model most per label | Medium |
| Random sample of auto-ALLOWs | The only way to measure what the system misses | Fixed, for example 200 a week |
| Candidate new terms | Tokens over-represented in blocked names and absent from the lexicon | Low, batched weekly |

The random sample is non-negotiable. Without it the false-allow rate is unknown, and the 90% figure cannot be trusted.

## 12.2 Admin actions

- Confirm or overturn the verdict, and set category, target group and severity.
- Add a lexicon term, variant or allow-phrase directly from the item under review.
- Add a token to the benign vocabulary.
- Mark an item as "needs second reviewer". HATE_SPEECH and HARMFUL_ACCUSATION items require two reviewers by default, because agreement between reviewers on these is lower than expected.

Items arrive pre-labelled by the LLM with its rationale, so most reviews are a confirm or a correction.

A lexicon term added from the console is a DRAFT that records who added it. A user with the `approver` role decides on it from the drafts page: activation writes a new lexicon version carrying both names, rejection retires the entry so its id is never reused, and both are audited. The store refuses activation by the person who drafted the entry, whatever roles they hold; rejection is open to them, so a drafter can withdraw their own draft. A DRAFT that came from the seed import has no recorded creator and may, for now, be activated by any approver (open inbox question, 2026-09-26). The replay check below goes in front of activation when it arrives.

## 12.3 Replay and diff

Before any lexicon, policy or model change is activated, the console replays it against two sets: the golden set (section 13) and the last 30 days of traffic. It shows the decisions that would change, grouped as new blocks, new allows and new reviews. A change that would newly block more than a set share of past traffic needs a second approver. This stops a well-meant three-letter term from blocking 4% of all names.

## 12.4 Reviewers

Reviewers must between them read the languages in the queue, so items are routed by detected language with a fallback pool. Exposure to abusive content is part of the job; the console should blur severe text until clicked and cap session lengths. All reviewer actions are audit-logged.
