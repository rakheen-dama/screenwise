# 16. Phased delivery plan

The plan assumes a cold start with no historical corpus of group names; if real data exists, Phase 0 shortens and the n-gram model can be trained before launch. Durations are rough estimates for a small team and need validating. The working version of this plan, with exit criteria, is `docs/plan/ROADMAP.md`.

| Phase | Delivers | Rough duration | Exit criterion |
| --- | --- | --- | --- |
| 0. Foundations | Taxonomy agreed; seed lexicon for English, Afrikaans, isiZulu, isiXhosa; seed restricted names; benign vocabulary from public name and place lists; first golden set of about 1,000 items | 4 to 6 weeks | Golden set passes on lexicon-only pipeline at agreed precision |
| 1. Deterministic service | Screen API, normalisation, matching, coverage, policy profiles, decision store, cache, hot reload | 6 to 8 weeks | p99 under 50 ms; first client integrated in shadow mode |
| 2. Deep review and admin console | LLM tier, review queue, lexicon editing with approval, replay and diff, audit log | 6 to 8 weeks | Reviewers clearing the queue daily; random audit running |
| 3. Learning | Exemplar similarity, LLM pre-labelling, n-gram model trained on accumulated labels, calibration, threshold tuning | 4 to 6 weeks | 90% single-call resolution at target error on audited traffic |
| 4. Depth | Remaining official languages in lexicon and vocabulary; transformer model; new text types | Ongoing | Per-language resolution within 10 points of English |

**Shadow mode first.** In Phase 1 the client calls the service but does not act on verdicts. This builds the traffic corpus, exposes false positives safely, and gives the first honest reading of the resolution rate.

**Language order.** English, Afrikaans, isiZulu and isiXhosa first, because they cover most expected traffic and have the most available resources. Sesotho, Setswana and Sepedi follow, then siSwati, isiNdebele, Xitsonga and Tshivenda. Until a language has lexicon and vocabulary depth, the uncertainty rule routes it to deep review, so weak coverage shows up as lower resolution and not as missed abuse.

**Lexicon sourcing** needs native speakers, not translation. Budget for paid linguistic consultants per language group to build and validate term lists, slang and false-positive traps.

# 17. Risks and open questions

The largest risk is data, not engineering: without native-speaker lexicons and labelled examples, the smaller languages will resolve poorly however good the architecture is.

| Risk | Effect | Mitigation |
| --- | --- | --- |
| Thin lexicon and vocabulary for smaller languages | Low resolution or missed abuse in those languages | Uncertainty rule routes to review; paid native-speaker consultants; per-language dashboards |
| Over-blocking innocent words and surnames | User frustration, client churn | Allow-phrases, benign vocabulary, replay before activation, appeals path |
| Evasion arms race | Rising false-allow rate | Multi-candidate normalisation, exemplar similarity, weekly new-term candidates |
| Reviewer disagreement on hate speech | Noisy labels, unstable model | Written guidelines with examples, two reviewers, agreement tracking |
| LLM weak on low-resource languages and slang | Wrong deep-review verdicts | Low-confidence escalation to humans; retrieved past decisions in the prompt |
| Slang and political language shift quickly | Stale lexicon | Drift metrics; candidate-term mining; periodic consultant review |
| Lexicon leak | Evaders learn the rules; the list itself is offensive content | Role-based access, no matched terms in API responses, audit log |

## Open questions

Answer these here, by PR. Task H-006 tracks them.

- [ ] Is there an existing corpus of real group names, even unlabelled? This decides whether a model can ship at launch.    
Not yet but one can be sourced. Require examples of what I am required to find. Also Perplexity AI can be used to get a starting set.
- [ ] May user text leave South Africa for deep review, or must the LLM run in-region?
Yes
- [ ] Is this one platform's internal service, or a multi-tenant product for several clients? It affects isolation, billing and whether exemplars are shared.
Single service
- [ ] Who owns the restricted-names list, and what is the approval chain?
I own it, along with claude ai
- [ ] Confirm the numeric targets in section 2, per severity tier.
- [ ] What does the client do with REVIEW while waiting: hold the name, allow provisionally, or show a placeholder?
allow provisionally
- [ ] What is the expected request volume at launch and at peak? It sizes the deployment and the LLM budget.
1000 per day
- [ ] Which public datasets and word lists have licences that allow commercial use?
- [ ] How many reviewers, covering which languages, will be available from Phase 2?
4 covering all languages
- 
