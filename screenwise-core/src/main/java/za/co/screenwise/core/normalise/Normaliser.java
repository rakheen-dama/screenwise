package za.co.screenwise.core.normalise;

import java.util.List;

/**
 * Produces the normalised candidates of one input. Evasion is ambiguous ("1" may stand for "i" or
 * "l"), so there may be several; every matcher runs over all of them.
 *
 * <p>Implementations are deterministic, thread-safe and hold no mutable state.
 */
public interface Normaliser {

    /**
     * Normalises {@code text}.
     *
     * @return at least one candidate, without duplicates, bounded by the implementation's cap. The
     *     first is the primary form: presentation characters removed, NFKC, look-alike letters
     *     folded to Latin and lower case, lossy only where the loss is visual identity. It is the one
     *     terms and vocabulary are indexed through, the one coverage reads, and the one stored and
     *     cached. Every other candidate is derived from it by lossy {@linkplain Step steps} and is
     *     its own primary.
     */
    List<NormalisedText> normalise(String text);

    /**
     * {@code text} with its marks dropped exactly as the diacritics {@linkplain Step step} drops them
     * from a candidate, put back into canonical form. Matchers ask for it to read a curated spelling
     * the way input without its marks is read, whatever the cap on candidates.
     *
     * @param text a candidate, usually the primary form of a curated spelling
     * @return {@code text} itself when it has no marks to drop
     */
    NormalisedText withoutMarks(NormalisedText text);
}
