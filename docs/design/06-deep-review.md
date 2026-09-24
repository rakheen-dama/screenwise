# 7. Deep-review tier (Phase 2)

Deep review sends the input to an LLM together with everything Tier 1 found, and returns a verdict with a short rationale. Items the LLM is also unsure about go to the human queue. Provider: Anthropic through Spring AI, behind `DeepReviewProvider` (ADR 0005).

**What the LLM receives**

- The original text and its normalised candidates.
- Tier 1 signals: lexicon hits with their metadata, model scores, benign coverage.
- The five to ten most similar past human decisions, with their outcomes.
- The taxonomy definitions and the policy profile's intent, such as "children's platform".

**What it returns** is structured JSON validated against a schema: category scores, target group, severity, detected languages, a confidence value and a two-sentence rationale. Invalid output is retried once, then escalated.

**Known limits.** Current LLMs are strong in English and Afrikaans, reasonable in isiZulu and isiXhosa, and noticeably weaker in Tshivenda, Xitsonga, isiNdebele and township slang. The prompt instructs the model to report low confidence when it does not recognise the language, and low confidence always escalates to a human.

**Safeguards**

- User text is passed as data inside a delimited field; instructions inside it are ignored by design and tested with injection cases in the golden set.
- Restricted-name hits never go to the LLM. They are deterministic and final.
- The provider is behind an interface, so the model can be swapped or run in-region if data-residency rules require it (section 14).
- Timeouts and provider outages degrade to ESCALATED, never to a silent ALLOW.

**Offline uses** of the same LLM matter as much as the live tier: pre-labelling the admin queue so reviewers confirm instead of labelling from scratch, generating obfuscation variants for new lexicon terms, and producing training labels for the local model.
