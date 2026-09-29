package za.co.screenwise.core.normalise;

import java.util.List;

/**
 * The normalisation pipeline (docs/design/04-tier1-pipeline.md, section 5.1). The primary candidate
 * is the {@linkplain CaseFold canonical form}: presentation characters removed, NFKC, look-alike
 * letters folded to Latin, lower case. It is lossy only where the loss is visual identity, and it
 * is what terms, names and vocabulary are indexed through.
 *
 * <p>Extra candidates come from the lossy {@linkplain Step steps} in this order: diacritics,
 * separators (joined, then flat), repeats, leet. Right after the primary come the two forms with
 * every step applied in that order (one through the joined separator candidate, one through the
 * flat one) and their leet readings, so that the cap can never drop the form an evader stacked every
 * trick into; then each step is applied to every candidate so far. Every derived candidate is put
 * back into canonical form, so each candidate is its own primary. Derivation stops at the cap; the
 * primary is always first and does not depend on the cap.
 */
public final class DefaultNormaliser implements Normaliser {

    /** The default cap on candidates per input, primary included. */
    public static final int DEFAULT_MAX_CANDIDATES = 16;

    private final int maxCandidates;

    /** With the {@linkplain #DEFAULT_MAX_CANDIDATES default cap}. */
    public DefaultNormaliser() {
        this(DEFAULT_MAX_CANDIDATES);
    }

    /**
     * @param maxCandidates cap on candidates per input, primary included; at least 1
     * @throws IllegalArgumentException if {@code maxCandidates} is below 1
     */
    public DefaultNormaliser(int maxCandidates) {
        if (maxCandidates < 1) {
            throw new IllegalArgumentException("maxCandidates must be at least 1");
        }
        this.maxCandidates = maxCandidates;
    }

    @Override
    public List<NormalisedText> normalise(String text) {
        NormalisedText primary = CaseFold.ofRaw(text);
        if (maxCandidates == 1) {
            return List.of(primary);
        }
        Candidates candidates = new Candidates(maxCandidates, primary);
        // The two full chains first, so that the cap can never drop the form an evader stacked every step into.
        NormalisedText stripped = Diacritics.strip(primary);
        chain(candidates, Separators.joined(stripped));
        chain(candidates, Separators.flat(stripped));
        for (int i = 0, n = candidates.size(); i < n && !candidates.isFull(); i++) {
            candidates.add(Diacritics.strip(candidates.get(i)));
        }
        for (int i = 0, n = candidates.size(); i < n && !candidates.isFull(); i++) {
            candidates.add(Separators.joined(candidates.get(i)));
        }
        for (int i = 0, n = candidates.size(); i < n && !candidates.isFull(); i++) {
            candidates.add(Separators.flat(candidates.get(i)));
        }
        for (int i = 0, n = candidates.size(); i < n && !candidates.isFull(); i++) {
            candidates.add(Repeats.collapse(candidates.get(i)));
        }
        for (int i = 0, n = candidates.size(); i < n && !candidates.isFull(); i++) {
            for (NormalisedText reading : Leet.readings(candidates.get(i), maxCandidates - candidates.size())) {
                candidates.add(reading);
            }
        }
        return candidates.toList();
    }

    @Override
    public NormalisedText withoutMarks(NormalisedText text) {
        NormalisedText stripped = Diacritics.strip(text);
        return stripped == text ? text : CaseFold.canonical(stripped);
    }

    /** Adds the form with every step applied on top of {@code separated}, and its leet readings. */
    private void chain(Candidates candidates, NormalisedText separated) {
        NormalisedText collapsed = Repeats.collapse(separated);
        candidates.add(collapsed);
        for (NormalisedText reading : Leet.readings(collapsed, maxCandidates - candidates.size())) {
            candidates.add(reading);
        }
    }
}
