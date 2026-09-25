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
     * @return at least one candidate, without duplicates. The first is the primary form: normalised
     *     without any lossy substitution, and the one that benign-vocabulary coverage reads.
     */
    List<NormalisedText> normalise(String text);
}
