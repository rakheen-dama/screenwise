# 5. Tier 1 pipeline

Tier 1 is everything that runs inside the first call: normalisation, restricted-name and lexicon matching, benign-vocabulary coverage, the local classifier and similarity to past decisions. At 100 characters all of it fits in a few milliseconds.

## 5.1 Normalisation

Normalisation produces several candidate forms of the input, not one, because evasion is ambiguous: "1" may stand for "i" or "l". The original text is always kept alongside, and every code point of every candidate maps back to the span of original code points it came from.

The **primary candidate** is the canonical form. It is lossy only where the loss is visual identity, and it is what lexicon terms, restricted names and benign vocabulary are indexed through, what coverage reads, and what is stored and cached.

| Canonical step | What it handles |
| --- | --- |
| Presentation stripping, before anything else | Unicode's default-ignorable code points (zero-width space and joiner, bidi marks, soft hyphen, tags, variation selectors, Hangul fillers; ICU's property), the format characters the property leaves out, emoji skin tones and the keycap mark; an emoji sequence reduces to its base code points |
| NFKD, confusable folding, `Locale.ROOT` lower case, NFC, per combining sequence | Full-width letters, ligatures, stylised fonts; a non-ASCII letter whose ICU confusable skeleton is ASCII letters alone becomes those letters (Cyrillic, Greek, Armenian, Cherokee, IPA, small capitals; ADR 0009), while ASCII never reaches the skeleton and a Latin letter whose skeleton only rewrites its mark stays; folding runs on decomposed text and again after case folding so both uppercase-only and lowercase-only look-alikes fold |

**Derived candidates** come from the lossy steps below, each applied to every candidate so far, in this order, and each put back into canonical form so that every candidate is its own primary. A candidate records which steps derived it (`Step`), so a matcher can weigh a hit found only in a derived form.

| Derived step | What it handles | Rule |
| --- | --- | --- |
| Diacritic stripping | Tshivenda, Sepedi and Afrikaans marks used or dropped inconsistently | Latin bases only; `ø đ æ` have no decomposition and stay |
| Separators, joined | `zz-bad-word`, `z z b a d w o r d society` | Punctuation between two word code points is deleted; a run of two or more whitespace-separated words of at most two code points is joined; other words keep their spaces |
| Separators, flat | A term spaced out as the whole input, `zz brand` | Every non-word code point removed; emitted last so the cap drops it first |
| Repeated-character collapse | Stretched spellings, `zzbaaadword` | Three or more of the same letter become one; doubles survive (`zz`, Afrikaans `ee`); digits never collapse |
| Leetspeak and symbols | `4` for a, `3` for e, `@`, `$`, `1` for i or l | `0 1 3 4 5 7 8 9 @ $ | +`; `1` and `|` give two readings; readings are per word, at most four per candidate (all first, all second, then the first and the second ambiguous position of each word flipped), so a term keeps both readings whatever stands before it |

**The digit-only rule.** A word made of digits alone is never leet-folded: `2024` is a year and `3 5 7` is three numbers, while `zzb4d` and `$$$` are spellings. The rule is applied to each candidate as it stands, so in the joined and flat candidates a number glued to a lettered word becomes part of that word and folds with it (`zzb4d 2024` yields `zzbad2o2a` in its flat form; an extra candidate can only add signals). An all-digit evasion is left to later tasks; it lowers coverage but does not by itself send a name to REVIEW.

**The cap.** At most 16 candidates per input by default (`SnapshotBuilder.maxCandidates`), primary included. The primary is always first and does not depend on the cap. Right after it come the two forms with every step applied (through the joined and through the flat separator candidate) and their leet readings, so the cap can never drop the form an evader stacked every trick into; then each step is applied to every candidate so far. Derived candidates are generated in that fixed order, de-duplicated and never empty, so the set for a given input is deterministic across versions of the same steps. A plain multi-word name yields two candidates (primary and flat); the worst case before the cap is 48.

**Known gaps, by design.** Multi-character substitutions (`rn` for `m`, `vv` for `w`) belong to bounded edit-distance matching (section 5.2). The leet symbols `@ $ | +` count as word code points, so `zz+bad+word` reads `zztbadtword` and never `zzbadword`. Repeats collapse before leet reads, so `zzb444d` reads `zzbaaad`. A letter whose look-alike is not an ASCII letter (Cyrillic `в`, lowercase Cherokee) is not folded; the unknown word lowers coverage but does not by itself reach REVIEW (ADR 0009). Emoji are reduced to their base code points here; treating an emoji as a token of its own is the tokeniser's job (T-024).

## 5.2 Lexicon matching

A bare word list fails in South Africa because many words are offensive in one language and innocent in another. Afrikaans alone gives "doos" (a box), "naai" (to sew) and "moer", which is harmless in "moerkoffie". Each lexicon entry therefore carries metadata.

| Field | Purpose |
| --- | --- |
| Term and variants | Canonical form plus known spellings |
| Language or languages | Used with the locale hint to weight ambiguous terms |
| Category, target group, severity | Maps the hit into the taxonomy |
| Match mode | Whole word, prefix, stem, or anywhere |
| Fuzzy tolerance | Edit distance allowed; zero for short terms, one or two for long severe terms |
| Allow-phrases | Contexts that cancel the hit, such as "naaimasjien" or "kaffir lime" |
| Status and provenance | Draft, active, retired; who added it and why |

Matching uses an Aho-Corasick automaton over all normalised candidates, rebuilt in memory when the lexicon version changes. Severe terms additionally get bounded edit-distance matching. Match mode matters for the Nguni and Sotho-Tswana languages, where offensive roots sit inside prefixed and suffixed words; those entries match as stems, with allow-phrases guarding against the Scunthorpe problem.

## 5.3 Benign vocabulary

A known-benign vocabulary is as valuable as the bad-word list, because the hard problem is confidently saying "this is fine" in a language the system barely knows. It holds South African first names, surnames, place names and common words across the official languages, plus group-name staples such as stokvel, burial society, church and school terms.

The pipeline computes coverage: the share of tokens recognised as benign. "Masakhane Stokvel Soweto" at 100% coverage with no other signals is a confident ALLOW. Tokens unknown everywhere lower confidence and push towards REVIEW. This signal is likely the single biggest lever on the 90% target.

## 5.4 Similarity to past decisions (Phase 3)

Every human-reviewed decision becomes an exemplar. New input is compared with exemplars two ways: character trigram similarity (Postgres `pg_trgm`) and embedding similarity (`pgvector`). When an admin blocks a name, near-variants are caught at once, with no retraining. To stay within the latency budget, the hot set of exemplars is mirrored in memory and refreshed on change.

## 5.5 Decision cache

Group names repeat heavily. A Caffeine cache keyed on normalised text, policy profile and versions returns prior decisions in microseconds. Any lexicon, model or policy version change invalidates the affected entries.
