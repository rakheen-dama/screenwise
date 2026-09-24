# 3. Architecture overview

The service is a cascade: cheap deterministic checks first, a small local model next, and an LLM only when the client asks for deep review. Each tier either settles the input or passes its evidence onward.

```mermaid
flowchart TD
  A[Client: POST /screen] --> B[Normalise text]
  B --> C[Restricted names match]
  B --> D[Lexicon match]
  B --> E[Benign vocabulary coverage]
  B --> F[Local ML classifier]
  B --> G[Similarity to past decisions]
  C --> H[Signal aggregation]
  D --> H
  E --> H
  F --> H
  G --> H
  H --> I[Policy profile]
  I --> J{Verdict}
  J -->|ALLOW or BLOCK| K[Final answer]
  J -->|REVIEW| L[Client calls deep review]
  L --> M[LLM with retrieved context]
  M -->|Still unsure| N[Human review queue]
```

The first call runs every box down to the verdict inside one JVM process. Deep review is a separate call the client chooses to make, and the human queue catches what the LLM cannot settle.

**Signals are separate from verdicts.** The engine produces signals: category scores, severity, matched evidence and an uncertainty measure. A per-client policy profile turns signals into ALLOW, BLOCK or REVIEW. A children's platform and an adult community share one engine with different thresholds, and tuning the 90% target becomes configuration, not code.

**Everything is versioned.** Each decision records the lexicon version, model version and policy version that produced it. This gives reproducibility for audits and lets a proposed change be replayed against past traffic before it goes live.

**Components**

| Component | Responsibility |
| --- | --- |
| Screening API | Sync endpoint, runs the Tier 1 pipeline, stores the decision |
| Deep-review API | Runs the LLM tier for a given decision, sync or async |
| Lexicon store | Postgres tables, loaded into in-memory automata, hot-reloaded on change |
| Model runtime | ONNX Runtime inside the JVM, model files versioned in object storage |
| Decision store | Every input, its signals, versions, verdict and any later review |
| Admin console | Review queue, lexicon editing, replay and diff, metrics |
| Training pipeline | Python, offline; consumes labelled decisions, produces model artefacts |

**Build phasing of the diagram:** Phase 1 builds normalisation, restricted names, lexicon, coverage, aggregation and policy. The local ML classifier and similarity boxes arrive in Phase 3; the engine exposes no-op extension points for them from the start.
