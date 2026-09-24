# 5. Tier 1 pipeline

Tier 1 is everything that runs inside the first call: normalisation, restricted-name and lexicon matching, benign-vocabulary coverage, the local classifier and similarity to past decisions. At 100 characters all of it fits in a few milliseconds.

## 5.1 Normalisation

Normalisation produces several candidate forms of the input, not one, because evasion is ambiguous: "1" may stand for "i" or "l". The original text is always kept alongside.

| Step | What it handles |
| --- | --- |
| Unicode NFKC and case folding | Full-width letters, ligatures, stylised fonts |
| Confusable folding (ICU4J SpoofChecker skeleton) | Cyrillic or Greek look-alikes, homoglyphs |
| Zero-width and control character removal | Invisible characters splitting a word |
| Diacritic stripping, as an extra candidate | Tshivenda, Sepedi and Afrikaans marks used or dropped inconsistently |
| Leetspeak and symbol substitution, multiple candidates | 4 for a, 3 for e, @, $, 1 for i or l |
| Repeated-character collapse | Stretched spellings |
| Separator removal, as an extra candidate | Letters split by spaces, dots or underscores |
| Emoji to token | Emoji used as words or as offensive symbols |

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
