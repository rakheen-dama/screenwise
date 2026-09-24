# 10. Policy profiles

A policy profile is versioned configuration that turns signals into a verdict, using two thresholds per category and severity. Below the lower threshold the category passes; above the upper threshold it blocks; between them the verdict is REVIEW.

```mermaid
flowchart LR
  S[Calibrated score] --> A{Below lower threshold?}
  A -->|Yes| P[Pass this category]
  A -->|No| B{Above upper threshold?}
  B -->|Yes| K[BLOCK]
  B -->|No| R[REVIEW]
```

The final verdict is the strictest result across all categories: any BLOCK blocks, otherwise any REVIEW reviews, otherwise ALLOW.

**Rules evaluated in order**

1. A restricted-name hit blocks, unless the client passed a verified-owner claim.
2. A SEVERE lexicon hit blocks, including fuzzy hits.
3. An exact match to a past human decision follows that decision.
4. Per-category thresholds apply to the combined score from lexicon, model and similarity signals.
5. An uncertainty rule sends the input to REVIEW when benign coverage is low and no model is confident, even if no category scored high.

Rule 5 is what stops the system confidently allowing text it does not understand.

**Reason codes**

Each rule that shapes a verdict adds its reason code to the response, listed once each in rule order. BLOCK and REVIEW always carry at least one; ALLOW may carry one, for example when it follows a past decision. New codes are additive.

| Rule | Reason code |
| --- | --- |
| 1 | RESTRICTED_NAME |
| 2 | LEXICON_SEVERE |
| 3 | PAST_DECISION |
| 4 | CATEGORY_THRESHOLD |
| 5 | UNCERTAIN |

**Example profiles**

| Profile | PROFANITY LOW | PROFANITY HIGH | HATE_SPEECH any | Uncertainty rule |
| --- | --- | --- | --- | --- |
| default | Allow | Block | Block at MEDIUM and above | Review below 60% coverage |
| strict (children, schools) | Block | Block | Block at LOW and above | Review below 80% coverage |
| lenient (adult community) | Allow | Review | Block at HIGH and above | Review below 40% coverage |

The coverage figures are placeholders to be tuned on real data. Widening the gap between thresholds lowers error and lowers single-call resolution; narrowing it does the reverse. Section 13 describes how to pick the point that meets both targets.
