# 10. Policy profiles

A policy profile is versioned configuration that turns signals into a verdict, using two thresholds per category and severity. At or below the lower threshold the category passes; above the upper threshold it blocks; between them the verdict is REVIEW.

```mermaid
flowchart LR
  S[Calibrated score] --> A{At or below lower threshold?}
  A -->|Yes| P[Pass this category]
  A -->|No| B{Above upper threshold?}
  B -->|Yes| K[BLOCK]
  B -->|No| R[REVIEW]
```

The final verdict is the strictest result across all categories: any BLOCK blocks, otherwise any REVIEW reviews, otherwise ALLOW.

**Profile model** (`screenwise-core`, package `policy`). A profile is data: a name, a version from 1, for every category but RESTRICTED_NAME a pair of thresholds at each of LOW, MEDIUM, HIGH and SEVERE, the uncertainty rule's two parameters, and the allow-list of verified owners from section 8. It is validated when built: thresholds ordered, every category and severity present, none for RESTRICTED_NAME (rule 1 decides names) or for severity NONE (a clean signal never decides); messages name the field and never a value. Boundary: a score at a threshold takes the lenient side, so a score above `review` reviews and a score above `block` blocks. Scores never exceed 1.0, so a threshold of 1.0 never fires: `(1.0, 1.0)` ignores a severity, `(0.5, 1.0)` reviews it but never blocks.

**Stored form** (T-043). A profile is a row of `policy_profile`: `name` and `version` are columns, and `rules` holds the rest as JSON, read by the app's `policy.PolicyProfileJson`:

```json
{"thresholds": {"PROFANITY": {"LOW": {"review": 1.0, "block": 1.0}, "MEDIUM": {"review": 0.5, "block": 1.0}, "HIGH": {"review": 0.5, "block": 0.8}, "SEVERE": {"review": 0.5, "block": 0.8}}, "...": {}},
 "uncertainty": {"minimumCoverage": 0.6, "modelConfidence": 0.9},
 "verifiedOwners": []}
```

Every field is required and unknown fields are refused, so a typo fails the load instead of quietly changing verdicts. A row that does not parse fails the snapshot load with a message naming the row and the field, never a value, and the previous snapshot keeps serving. Each instance serves the ACTIVE version of every name. A name has at most one ACTIVE version, a stored version's rules never change and only a DRAFT may be deleted (a new version carries new rules), every change is audited, and any change notifies the instances, which reload as they do for a lexicon change. A data set without an ACTIVE `default` is refused, because a request that names no profile gets `default`. Activation is a database operation in Phase 1 (runbook, Policy profiles); console editing is Phase 2.

**Rules evaluated in order**

1. A restricted-name hit blocks, unless the client passed a verified-owner claim for that entry and the profile's allow-list permits it. A skipped hit stays in the evidence, with the skip recorded.
2. A SEVERE lexicon hit blocks, including fuzzy hits. A universal entry's near miss on a benign word (`LEXICON_FUZZY_BENIGN`, section 5.2) never blocks and never reaches rule 4, whatever its severity and score: unless another rule blocks, the text goes to REVIEW. Tier 1 never allows it on its own (the owner: never ALLOW, never BLOCK), but the review it asks for may: unlike the rest of rule 2 it yields to rule 3, since a human's past decision on the exact text is that review, and deep review may settle it as it settles any REVIEW.
3. An exact match to a past human decision follows that decision. The similarity stage reports an exact match as its own signal source, `PAST_DECISION`, carrying the category and severity the reviewer assigned; severity NONE means they allowed the text. It outranks rules 4 and 5 but not rules 1 and 2, apart from rule 2's near-miss review; when two exact matches disagree, the block wins. A past ALLOW that rule 1 or 2 then overrides still keeps rule 4 out of the decision: the block carries only the code of the rule that made it. Near matches are ordinary `SIMILARITY` signals for rule 4.
4. Per-category thresholds apply to the combined score from lexicon, model and similarity signals, at the signal's severity. A signal in the RESTRICTED_NAME category from any source but the restricted-name list is ignored. See *Signal aggregation* below.
5. An uncertainty rule sends the input to REVIEW when benign coverage is below the profile's minimum and no model is confident, even if no category scored high. A model is confident when its certainty, `max(score, 1 - score)`, reaches the profile's model-confidence threshold: a model sure the text is clean counts as much as one sure it is not.

Rule 5 is what stops the system confidently allowing text it does not understand.

**Signal aggregation** (T-026)

Each source reaches the verdict in one place. Restricted names are rule 1's alone. SEVERE lexicon hits, exact or fuzzy, and a universal entry's near miss are rule 2's. An exact past decision is rule 3's. Benign coverage is not a signal but rule 5's measure. Everything else, lexicon hits below SEVERE, model and near-match similarity signals, meets rule 4 through one combined score per category and severity.

- *Across candidates and readings,* the matchers have already aggregated: one signal per occurrence, however many candidates, spellings and readings found it, scoring by provenance: 1.0 for a spelling as curated in the primary candidate, 0.9 when only derived candidates or readings find it (`DERIVED_SCORE`), 0.75 when only fuzzy matching does (`FUZZY_SCORE`), section 5.2. Identical signals from any source collapse to one.
- *Across signals and sources,* the combined score of a category and severity is the **maximum** over its signals, which crosses a threshold exactly when one signal does. A threshold block reports the highest score that crossed as its confidence.
- *Why not a sum or noisy-OR.* A calibrated model gives every category a small score on clean text; combining scores as independent evidence would let a model at 0.3, below any review band, lift a fuzzy HIGH hit (0.75) past the block threshold, turning a REVIEW into a BLOCK on nothing. The sources are not independent either: a local classifier learns from text that holds the lexicon's terms, and near matches are past texts the same matchers scored. And a combined score that is not a calibrated score breaks section 13's tuning, which sets thresholds against one. With the maximum, a low score from one source never lifts or lowers another's, and each source is tuned on its own scale.
- *Repeated hits do not escalate.* Three MEDIUM profanities review as one does under `default`; severity belongs to the entry, and a name that should block for its count is a lexicon or golden-set question, not a sum.
- *Severities stay apart.* A HIGH signal is judged at HIGH and does not count again at MEDIUM; the built-in tables are monotonic, so counting it twice could only add blocks no row asks for.

Revisit with an ADR when Phase 3 brings a model and reviewed golden data to measure a combination against.

**Reason codes**

Each rule that shapes a verdict adds its reason code to the response, listed once each in rule order. BLOCK and REVIEW always carry at least one; ALLOW may carry one, for example when it follows a past decision. A past ALLOW that rule 1 or 2 overrides adds no code. New codes are additive.

| Rule | Reason code |
| --- | --- |
| 1 | RESTRICTED_NAME |
| 2 | LEXICON_SEVERE |
| 2 | LEXICON_NEAR_MISS (REVIEW only) |
| 3 | PAST_DECISION |
| 4 | CATEGORY_THRESHOLD |
| 5 | UNCERTAIN |

**Confidence**

Every decision carries one number in [0, 1], defined here and nowhere else.

- For a BLOCK, or an ALLOW that follows a past decision: the highest score among the signals that produced the verdict. A restricted name scores 1.0 by construction; an exact past decision reports the score the similarity stage gives it, 1.0 for an identical text; an exact lexicon hit found only in derived candidates scores 0.9 (section 5.2); a fuzzy SEVERE hit reports its own score, 0.75 (section 5.2); a threshold block reports the highest score that crossed a block threshold.
- Otherwise: the engine's grasp of the text, the larger of the benign-coverage ratio and the certainty of the most certain confident model. An ALLOW is therefore never below the profile's minimum coverage. For a REVIEW the number says how much of the text the engine understood, not how sure it is that a review is needed.

**Example profiles**

| Profile | PROFANITY LOW | PROFANITY HIGH | HATE_SPEECH any | Uncertainty rule |
| --- | --- | --- | --- | --- |
| default | Allow | Block | Block at MEDIUM and above | Review below 60% coverage |
| strict (children, schools) | Block | Block | Block at LOW and above | Review below 80% coverage |
| lenient (adult community) | Allow | Review | Block at HIGH and above | Review below 40% coverage |

The three are built into `screenwise-core` as version 1 (`PolicyProfile.defaultProfile()`, `strictProfile()`, `lenientProfile()`), and a migration seeds them as data (`PolicyProfileSeedTest` keeps the two equal). The full placeholder tables, where a "Block" cell reviews above 0.5 and blocks above 0.8, a "Review" cell reviews above 0.5, "Allow" never fires, SEVERE blocks everywhere and the model-confidence threshold is 0.9:

| default | LOW | MEDIUM | HIGH | SEVERE |
| --- | --- | --- | --- | --- |
| PROFANITY, INSULT, SEXUAL, GRAPHIC | Allow | Review | Block | Block |
| HATE_SPEECH and the rest | Review | Block | Block | Block |

| strict | LOW | MEDIUM | HIGH | SEVERE |
| --- | --- | --- | --- | --- |
| every category | Block | Block | Block | Block |

| lenient | LOW | MEDIUM | HIGH | SEVERE |
| --- | --- | --- | --- | --- |
| PROFANITY, INSULT, SEXUAL, GRAPHIC | Allow | Allow | Review | Block |
| HATE_SPEECH and the rest | Allow | Review | Block | Block |

"The rest" is HARASSMENT_OR_ABUSE, VIOLENCE_OR_THREAT, INCITEMENT_POLITICAL, HARMFUL_ACCUSATION, CRIMINAL_AFFILIATION and SCAM_OR_IMPERSONATION; the grouping is a placeholder for a human to confirm (inbox, T-025). The coverage figures and bands are placeholders to be tuned on real data. Widening the gap between thresholds lowers error and lowers single-call resolution; narrowing it does the reverse. Section 13 describes how to pick the point that meets both targets.
