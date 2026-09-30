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

**Known gaps, by design.** Multi-character substitutions (`rn` for `m`, `vv` for `w`) belong to bounded edit-distance matching (section 5.2). The leet symbols `@ $ | +` count as word code points, so `zz+bad+word` reads `zztbadtword` and never `zzbadword`. Repeats collapse before leet reads, so `zzb444d` reads `zzbaaad`. A letter whose look-alike is not an ASCII letter (Cyrillic `в`, lowercase Cherokee) is not folded; the unknown word lowers coverage but does not by itself reach REVIEW (ADR 0009). Emoji are reduced to their base code points here; the tokeniser then makes each one a token of its own for coverage (section 5.3), while the matchers keep treating it as a boundary.

## 5.2 Lexicon matching

A bare word list fails in South Africa because many words are offensive in one language and innocent in another. Afrikaans alone gives "doos" (a box), "naai" (to sew) and "moer", which is harmless in "moerkoffie". Each lexicon entry therefore carries metadata.

| Field | Purpose |
| --- | --- |
| Term and variants | Canonical form plus known spellings |
| Language or languages | Where the term is offensive, for curators and reports; `all` alone marks a universal entry. The locale hint does not weigh it in Phase 1 (see *The locale hint*) |
| Category, target group, severity | Maps the hit into the taxonomy |
| Match mode | Whole word, prefix, stem, or anywhere |
| Fuzzy tolerance | Edit distance allowed; zero for short terms, one or two for long severe terms |
| Allow-phrases | Contexts that cancel the hit, such as "naaimasjien" or "kaffir lime" |
| Status and provenance | Draft, active, retired; who added it and why |

**Universal entries.** Some terms are offensive whatever language the text is in, even where the same spelling is an ordinary word in one language. They live in one file, `data/lexicon/all.csv`, with ids `LEX-all-<number>` and the languages column reading exactly `all` (`LanguageTag.ALL`); the loader refuses `all` beside another tag or with a region, in any other lexicon file (the synthetic examples excepted, since they pin every row shape in one file and seed the test stacks) and on a row with allow-phrases, and the validator refuses a spelling that is ACTIVE both in `all.csv` and in another entry, naming both ids. `LexiconEntry.isUniversal()` is the one test of the meaning, which is that nothing tied to the language of the text weakens the entry. No allow-phrase cancels it, even one that reaches it from the database: the matcher does not index them. A near miss on a benign word sends the text to REVIEW instead of being dropped (see *Guards* below). The locale hint never lowers its signal (below). An exact hit already beats the benign vocabulary for every entry (section 5.3).

**The locale hint** (T-026). `ScreeningRequest.localeHint` reaches the engine and changes no signal in Phase 1: every entry matches and scores the same whatever the hint, universal entries included, and no check is ever skipped. Weighting ambiguous terms by the hint waits for Phase 3, for four reasons. The lexicon has no field that marks which entries are ambiguous, so any rule would weigh every entry of another language down, slurs included. There is no reviewed golden data (H-005) to tune a weight against. South African names code-switch, so a name hinted `en` routinely holds Afrikaans or isiZulu words. And the hint comes from the client, often from the end user's interface language, so a signal it could lower is a signal an evader could lower by changing a setting. A later rule may only raise a signal, never lower a universal entry's, and needs the golden set to show it helps.

Matching uses an Aho-Corasick automaton over all normalised candidates, rebuilt in memory when the lexicon version changes. Severe terms additionally get bounded edit-distance matching. Match mode matters for the Nguni and Sotho-Tswana languages, where offensive roots sit inside prefixed and suffixed words; those entries match as stems, with allow-phrases guarding against the Scunthorpe problem.

**Match modes** bind on each candidate, with word boundaries from the tokeniser's `Words`:

| Mode | A hit counts when |
| --- | --- |
| Whole word | nothing word-like touches it on either side |
| Prefix | it starts a word |
| Stem | anywhere inside a word |
| Anywhere | anywhere, even across the input's word boundaries |

A term is made of word code points, so on any one candidate a stem and an anywhere entry find the same hits. They differ in the **flat candidate** (`Step.FLAT`), which runs the whole input together: there a root could straddle two innocent words of any multi-word name. In a flat candidate only anywhere entries may match inside the text; any other hit must cover every word of it, which is the flat candidate's purpose, a term spaced out as the whole input. The joined candidate only joins what evaders split (punctuation inside a word, runs of one- and two-letter words), so every mode applies there as usual.

**Readings of a curated spelling.** Normalisation is lossy for input, so each curated spelling is indexed in the matching readings: as curated (its primary form), run together (the spaces and punctuation between its words removed; a spelling holding an emoji or a symbol outside its words is never run together, since that would widen it to its words alone), without its marks, and both, leaving out a reading that repeats an earlier one. The marks are dropped by the normaliser's own diacritics step (`Normaliser.withoutMarks`), never by rules of the matcher's own. Terms, variants and allow-phrases all get these readings. `zzrôot` therefore matches `zzroot`, and `zzbad word` matches `zzbadword` in every mode, since the run-together reading is one word. A curated spelling without marks already matched marked input through the input's diacritics candidate. A hit through a derived reading of the spelling is derived like a hit in a derived candidate (see *Score of a derived hit*). Fuzzy matching still compares the primary form only, so a mark the input leaves off costs one edit of an entry's tolerance.

- *Known limitation: marks that tell words apart.* Stripping marks can merge a term with an innocent word that the marks keep apart. The validator reports every benign token that equals a spelling once both lose their marks (section 5.3), but a curator has no remedy short of changing or retiring the entry: an allow-phrase must contain the term, and one that reads the same without marks cancels the marked word too. Whether some entries should treat their marks as significant is a lexicon question (HUMAN-INBOX, from T-047).
- *Known limitation: run-together terms inside compounds.* A stem or anywhere entry of several words also matches its words run together inside a longer word, where Afrikaans compounds and agglutinated Nguni and Sotho words can hold them by chance. Nothing checks for that yet (T-047 follow-ups).

**Allow-phrases** are indexed like terms, in every reading. A phrase is therefore recognised as written, run together, with separators the joined candidate removes, and with or without its marks. One case is not covered: a phrase of three or more words joined in only some places, inside a longer name. A phrase binds with its entry's match mode: a whole-word entry's phrase must be whole words (`zzbadword lime` does not cover `zzbadword limerick`), and a stem entry's phrase covers inflected forms. An occurrence of the phrase in any candidate cancels the hits of **its own entry** that lie inside it in the original text, in every candidate. A second occurrence of the term outside the phrase still counts, and other entries are untouched.

**One signal per occurrence.** Hits are placed in original code points. Hits of one entry whose spans overlap are one occurrence (sorted by start, merged while the next starts before the current ends, so touching spans stay apart), whether they come through several candidates, the term and a variant, or overlapping matches. Each occurrence gives one signal whose evidence is the entry id and the span. The span never leaves the app: it is stored with the decision for the console, and API responses carry reason codes only.

**Score of a derived hit.** An occurrence scores 1.0 when the primary candidate contains a spelling as curated, and 0.9 (`LexiconMatcher.DERIVED_SCORE`) when only derived candidates or derived readings of a spelling find it. A derived candidate is a reading of the text, not the text, and readings produce accidental hits: `3rd` reads `erd`, and diacritic stripping merges words that the marks keep apart. 0.9 is above every block threshold of the built-in profiles, so no verdict changes. A profile can still send obfuscated-only hits to REVIEW by blocking above 0.9, and a SEVERE hit blocks by rule 2 whatever its score. For an obfuscated-only block, the confidence reports 0.9. The value is a placeholder to tune on the golden set. Fuzzy hits score below it (exact, then derived exact, then fuzzy).

**Bounded edit distance.** An entry with a fuzzy tolerance of 1 or 2 also matches spellings that many edits away: substitution, insertion, deletion and a swap of two neighbours each cost 1 (optimal string alignment). Only HIGH and SEVERE entries of at least 6 code points (10 for tolerance 2) may carry one; the loader refuses others, and the matcher applies the same rule to entries from the database (`LexiconLoader.minimumFuzzyLength`). A spelling is compared with one word of a candidate at a time, in every candidate, and binds as exact hits do: a whole word, a prefix, or anywhere inside the word for stem and anywhere entries; in the flat candidate only anywhere entries may match inside it. A spelling of several words has no fuzzy form, so the loader refuses tolerance on one. Within one word, overlapping alignments form a group that reports its best (fewest edits, then leftmost, then longest); a group containing the exact spelling is left to the exact matcher.

- *Guards.* A fuzzy hit is dropped when the benign vocabulary lists its aligned text, the word holding it, or a word or token of the primary candidate whose span contains it; a derived reading of a benign word (marks stripped, digits read as letters) is therefore judged by the word as written. A hit straddling several benign words of the flat candidate stays, since catching a term spaced out as the whole input is what that candidate is for. Allow-phrases cancel fuzzy hits of their entry as they cancel exact ones. Exact hits are never guarded by vocabulary. A universal entry's guarded hit is kept instead and marked near-benign; an occurrence is near-benign only when every hit in it is, so an exact hit or an unguarded fuzzy hit of the same occurrence wins.
- *Signal.* A fuzzy hit joins the exact hits of its entry, so one occurrence is one signal. An occurrence with any exact hit is `LEXICON`; one found only fuzzily is `LEXICON_FUZZY` (`LEXICON_FUZZY_BENIGN` when near-benign, which rule 2 sends to REVIEW with `LEXICON_NEAR_MISS` and never blocks), scores 0.75 (`LexiconMatcher.FUZZY_SCORE`, whatever the distance) and carries the fewest edits in its evidence beside the span. 0.75 lies between the built-in HIGH review (0.5) and block (0.8) thresholds, so a fuzzy HIGH hit goes to REVIEW, while a fuzzy SEVERE hit blocks by rule 2 and reports 0.75 as its confidence. A placeholder for the golden set, like 0.9.
- *Structure and cost.* The spellings sit in code-point tries, one per kind of alignment (from the word's start, or anywhere in it), candidate kind and tolerance. A walk keeps one row of the distance table per trie node as a bit set per distance, so a node costs a few machine words whatever the word's length, and a subtree is skipped once no column is within tolerance or its spellings cannot fit the word's length. Where a spelling floating inside a word hits, a plain table along that spelling alone recovers where the alignment began. A word met in several candidates is searched once, and a trie is skipped for a word holding fewer of its spellings' code points than its shortest spelling needs. With 48,000 exact and 2,000 fuzzy entries of random spellings at the largest tolerance their length allows, matching an ordinary name, a name of near misses or one word of 100 near misses takes under 0.5 ms at p99 (`LexiconMatcherTimingTest`). The cost grows linearly with the normalised length and the number of candidates, so 100 code points that NFKD expands four- to eighteenfold cost more. The costliest found, the 100 code points with the longest NFKD forms (Greek folding to Latin, 16 candidates), takes about 2.3 ms at p99 with that lexicon and 6.4 ms with 2,000 anywhere entries at tolerance 2, about twenty times an ordinary name. Those inputs are bounded relative to the ordinary name, as normalisation's are, to catch a super-linear regression.
- *Known limitation: universal near misses.* A universal entry's near miss on a benign word is the one REVIEW that carries `LEXICON_NEAR_MISS` and a SEVERE (or HIGH) category score at 0.75. A caller sweeping a public word list therefore learns which listed words sit within an edit or two of a universal term, and of which category, and can then probe their neighbours for the exact spelling. Accepted: the owner requires the REVIEW, the category scores already say most of it, and rate limits bound the sweep; the fixed-score remedy proposed in T-022's follow-ups should cover this signal's category score too.
- *Known limitation: the score of a fuzzy block.* A fuzzy-only SEVERE block reports 0.75 where an exact one reports 1.0 (0.9 when derived), in the category score and the confidence. A caller probing one letter at a time can therefore tell a near miss from the exact spelling, which narrows the search for a lexicon term (`security.md`: no differences that reveal which rule fired). Accepted for Phase 1 because a BLOCK already outlines the neighbourhood and rate limits bound probing; the remedy, reporting every rule-2 block at one fixed value, is proposed in T-022's follow-ups.

On 50,000 synthetic entries, a share of them spelled with a mark or a space, the automaton builds in about 0.35 s. Matching all 16 candidates of a 100 code point name takes about 15 µs, well inside the 1 to 2 ms stage budget (section 14).

## 5.3 Benign vocabulary

A known-benign vocabulary is as valuable as the bad-word list, because the hard problem is confidently saying "this is fine" in a language the system barely knows. It holds South African first names, surnames, place names and common words across the official languages, plus group-name staples such as stokvel, burial society, church and school terms.

The pipeline computes coverage: the share of tokens recognised as benign. "Masakhane Stokvel Soweto" at 100% coverage with no other signals is a confident ALLOW. Tokens unknown everywhere lower confidence and push towards REVIEW. This signal is likely the single biggest lever on the 90% target.

**Tokens are not the matchers' words.** `Words` gives two segmentations of the primary candidate. The matchers bind on words, runs of letters, digits and marks, so an apostrophe, a hyphen or an emoji ends a word and `zzbadword's`, `zzbadword-club` and `zzbadword🔥` still hold a whole-word term. Coverage counts tokens:

| Input | Tokens | Rule |
| --- | --- | --- |
| `O'Brien`, `Riverbank-Runners`, `St Mary’s` | `o'brien`, `riverbank-runners`, `st`, `mary’s` | A single apostrophe (`'` `’`) or hyphen (`-` `‐`, and the en dash `–` that phone keyboards substitute) between two word code points joins; one at an edge or doubled does not |
| `Class of 2024` | `class`, `of`, `2024` | Digits are word code points. A number is unknown unless listed: `88` and `1488` are hate codes, so numbers are not benign by default |
| `Soweto 🔥🔥 🇿🇦` | `soweto`, `🔥`, `🔥`, `🇿🇦` | Each emoji (Unicode `Extended_Pictographic`, which includes `©`, `★`, `❤`) is a token; two regional indicators are one (a flag). A listed emoji counts as known; an unlisted one is not counted at all, so decoration neither raises nor lowers coverage. An offensive emoji is a lexicon entry, matched whatever the coverage |

A token is known when the vocabulary lists it whole (joiners compare in their ASCII form), or when it is joined and every part is known. A one-letter part next to an apostrophe (`'s`, `'n`, `o'`, `d'`) is a clitic and is skipped, provided another part counts: `sipho's` is known through `sipho`. Stop words such as `and`, `van` and `se` get no special rule; they are `WORD` tokens in the vocabulary like any other.

Coverage reports the token count, how many are known, the unknown count and the length of the longest unknown token, never its text. No tokens means ratio 0, so empty or symbol-only input is uncertain.

**The index.** Tokens are packed as UTF-8 in one byte array, each behind its length and a mask of the kinds it is listed under (`NAME`, `PLACE`, `WORD`), and found through an open-addressing table of offsets. Lookup hashes and compares the input's code points in place and allocates nothing per token. For 2 million synthetic tokens of about 8 letters it holds 32 MB, against about 180 MB for a `HashSet<String>` and 17 MB for sorted 64-bit hashes, which were rejected because a colliding unknown token would count as benign. Covering a 100 code point name takes about 1 µs; building takes about 2.5 s, off the hot path.

**Vocabulary lines.** A curated vocabulary line must normalise to exactly one token, or the loader reports it by line: `st.`, `'n` or `mary--jane` could never be matched.

**Tokens that are lexicon spellings.** `DataSetValidator.findings()` reports a benign token that is the term or a variant of a lexicon entry that is not retired (compared after NFC), by vocabulary file, line and entry id. A finding does not fail validation: at runtime the lexicon wins unless an allow-phrase covers the context. A universal entry's finding says it is expected, since that term is blocked by design wherever the vocabulary lists it. A token that differs from a spelling but equals it once both lose their marks is a finding too, never expected, because the lexicon matches it as a derived reading (section 5.2). `DataDirectoryValidationTest` publishes them for the repository's own data. The importers of the approved sources (`scripts/vocab/`, T-044) run the same rule and leave such tokens out, so an imported list produces no findings.

## 5.4 Similarity to past decisions (Phase 3)

Every human-reviewed decision becomes an exemplar. New input is compared with exemplars two ways: character trigram similarity (Postgres `pg_trgm`) and embedding similarity (`pgvector`). When an admin blocks a name, near-variants are caught at once, with no retraining. To stay within the latency budget, the hot set of exemplars is mirrored in memory and refreshed on change.

## 5.5 Decision cache

Group names repeat heavily. A Caffeine cache returns the engine's earlier result in microseconds (T-034, ADR 0011). Its key is:

- the original text, not the normalised text, because signals carry spans into the original, and a result cached for one spelling would store wrong evidence for another;
- the text type, policy profile, locale hint and owner claims;
- the lexicon, model and policy versions.

Any version change leaves older entries unreachable; they age out, because entries expire after minutes. A hit still records a new decision: one call, one decision. Returning an earlier decision is idempotency's job (`clientRef`, section 3).
