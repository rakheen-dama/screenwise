# 0009. Confusable folding uses ICU4J skeletons per code point, not a hand-kept table

- Status: proposed
- Date: 2026-09-26 (first draft 2026-09-25 proposed a JDK-only table; the owner relaxed the dependency rule and the decision flipped)
- Deciders: product owner (accepts), agent (proposes, T-020)

## Context

Section 5.1 of the Tier 1 design lists confusable folding (Cyrillic and Greek look-alikes, homoglyphs) as a canonical normalisation step. The fold runs on the primary candidate, which is the decision cache key (T-034), the stored `normalised_text` (T-011) and what lexicon terms, restricted names and benign vocabulary are indexed through. Whatever folds must therefore be deterministic, versioned with the code and must not damage ordinary text, including the Latin letters with marks that Afrikaans, Sepedi and Tshivenda use.

Core may take library dependencies (owner, 2026-09-26): "pure Java" means no Spring and no I/O, not no libraries, and a library that means less code of our own is preferred. The earlier draft of this ADR argued from a JDK-only allowlist and jar size; those arguments are void.

Facts checked on 2026-09-25 and 2026-09-26 with ICU4J 77.1 (Unicode 16, the same as JDK 25):

- Unicode's confusable data (UTS #39) is built for identifier comparison. Applied to a whole string, a skeleton folds `1`, `l`, `I`, `|` and Ukrainian `І` to one letter, `0` to `O`, and applies multi-character rules (`rn` to `m`). That would erase both readings of `1`, break the digit-only rule and make the output wrong as stored or cached text.
- Applied to one non-ASCII letter at a time, the same data answers the question we have: which ASCII letters does this letter read as? Cyrillic `а` gives `a`, Armenian `օ` gives `o`, IPA `ɑ` gives `a`, Cherokee `Ꭺ` gives `A`, `œ` gives `oe`. Some answers are not ASCII: Cyrillic `в` gives a small capital `ʙ`, `š` gives `s` with a breve, `İ` gives `l` with a dot. Those must be left alone.
- One skeleton call per non-ASCII letter costs about 80 ns; memoised per code point it is negligible.
- ICU also exposes the `Default_Ignorable_Code_Point` property, which is the list of invisible characters the normaliser must strip. The hand-kept list in the first draft missed Hangul fillers and was corrected twice in review.

## Options considered

1. **A JDK-only table generated from `confusables.txt` by a committed script** (the first draft). 79 entries, Cyrillic and Greek only, plus three Latin letters; a Python script to regenerate it; a test for its invariants. Costs: our own code and data to maintain against every Unicode release, a coverage gap for every other script (Armenian, Cherokee, Latin small capitals, IPA) that the security review showed ends in ALLOW, and a second hand-kept list for invisible characters. Rejected once the dependency rule was relaxed: it rewrites what a library provides.
2. **ICU4J `SpoofChecker.getSkeleton` on the whole text.** Least code, but the identifier semantics above make it wrong for text normalisation. Rejected.
3. **ICU4J `SpoofChecker.getSkeleton` per non-ASCII letter, accepted only when the skeleton is ASCII letters alone**, plus `UCharacter.hasBinaryProperty(DEFAULT_IGNORABLE_CODE_POINT)` for invisible characters. ASCII never reaches the skeleton, so the `1`/`l`/`0` and `rn` rules never apply; a Latin letter whose skeleton only rewrites its mark stays as it is and the diacritics step handles it; letters whose look-alike is not ASCII stay unfolded and unknown. Every script ICU knows is covered. Cost: a 14.7 MB jar in core and the image, ICU's Unicode version alongside the JDK's, and a few artefacts inherited from the data (a capital `І`, `Ӏ` or `Ι` folds to `l`, as ICU says a capital I in running text reads).

## Decision

Option 3. Core depends on ICU4J, named in the ArchUnit allowlist (`CORE_DEPENDS_ONLY_ON_NAMED_LIBRARIES`) and pinned in the parent POM (`icu4j.version`), because the Spring Boot BOM does not manage it. `Confusables` folds one code point at a time through the skeleton and accepts only ASCII-letter answers, memoised per code point; `Presentation` strips default-ignorable code points through the ICU property, plus the format characters the property leaves out, emoji skin tones and the keycap mark. Folding runs before and after case folding so uppercase-only and lowercase-only look-alikes both fold. No table and no generator script live in the repository.

Checkable rule: `screenwise-core/pom.xml` declares `com.ibm.icu:icu4j`; `Confusables` contains no code point table; `ConfusablesTest` states the accept-only-ASCII contract with Latin letters that must not fold.

## Consequences

- Coverage follows ICU's data: Armenian, Cherokee, IPA and Latin small capital look-alikes fold today, and new ones arrive with an ICU upgrade, which is a version bump reviewed in a PR. The T-020 follow-up on unfolded homoglyphs shrinks to the letters whose look-alike is not ASCII (`в`, lowercase Cherokee); those remain unknown words and lower coverage, but the default profile allows anything at 60% coverage, so one such word among three known ones is ALLOW. Closing that is a policy decision, proposed as a follow-up.
- A genuinely Greek or Cyrillic name is partly Latinised in `normalised_text` (`Νίκος` becomes `nίκos`); `original_text` keeps the truth, and such names go to REVIEW on coverage anyway. A Greek word gets two primaries depending on its sigma: `ΑΣ` folds to `ao` while `ας` keeps its final `ς`, which has no ASCII look-alike.
- The primary candidate depends on two Unicode versions: the JDK's (through `Normalizer`, `Character.getType` and lower-casing) and ICU's (skeletons, the ignorable property). Upgrading either can change `normalised_text` and the cache key for a few inputs. That is the inbox question on a normaliser version.
- Start-up loads ICU data on first use, a few milliseconds; the timing test covers the hot path after warm-up (about 30 µs for 100 code points at the cap, under 300 µs for the worst input found).
- Multi-character substitutions (`rn` for `m`, `vv` for `w`) are still not confusables here; they are edit-distance territory (T-022).

## How we would know this was wrong

Golden-set evasion cases using look-alikes whose skeleton is not ASCII, in numbers, or ordinary names mangled by a fold that the accept-only-ASCII gate let through. Either would mean adding a small post-map (small capitals to ASCII) or narrowing the gate by script; neither reopens the dependency.
