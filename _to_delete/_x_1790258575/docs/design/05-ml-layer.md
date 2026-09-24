# 6. ML layer (Phase 3 and 4)

Start with a character n-gram classifier and add a fine-tuned African-language transformer once labelled data exists. Managed moderation APIs are a weak fit and are used, at most, as one extra signal for English text.

| Option | Strengths | Weaknesses | Role |
| --- | --- | --- | --- |
| Character n-gram model (fastText or logistic regression) | Robust to obfuscation and agglutination; microsecond inference; retrains in seconds | Shallow understanding of meaning | First model |
| Fine-tuned transformer (AfroXLMR family) | Best accuracy on SA languages and code-switching | Needs thousands of labelled examples; 10 to 20 ms on CPU | Second model, once data exists |
| Embedding similarity (section 5.4) | Learns instantly from admin decisions | Multilingual embeddings are weak on smaller SA languages | Alongside trigrams |
| Managed APIs (Comprehend, others) | No training needed | Comprehend toxicity is English-only; US-centric norms; adds a network hop | Optional English signal, off the sync path |

**Why character n-grams first.** Offensive roots in isiZulu, isiXhosa, Sesotho and related languages appear inside longer word forms, and slang such as Tsotsitaal and Kaaps has no fixed spelling. Character-level features cope with both, where word-level models see only unknown tokens.

**Serving.** Models are exported to ONNX and run inside the JVM through ONNX Runtime, keeping the first call free of network hops. Model files are versioned artefacts; promotion is a configuration change with instant rollback.

**Training.** Training runs offline in Python. Its inputs are human-reviewed decisions, LLM-labelled samples that a human has spot-checked, and synthetic obfuscation variants generated from the lexicon. The LLM acts as a teacher: its labels, corrected by admins, are distilled into the small model. This cycle is what raises single-call resolution over time.

**Calibration.** Raw model scores are calibrated (isotonic or Platt scaling) per category, so that a score of 0.9 means roughly 90% likelihood. The two-threshold policy in section 10 depends on this.

**Public data to evaluate.** The AfriHate dataset is understood to include isiZulu and isiXhosa hate-speech labels; SADiLaR and the Masakhane community publish corpora and word lists for SA languages. Licences and label quality need checking before use.

**Language identification** is kept as a feature for the models, not a routing gate. On five words of mixed isiZulu, English and slang it is wrong too often to decide which checks run.
