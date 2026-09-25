package za.co.screenwise.core.match;

import za.co.screenwise.core.normalise.Normaliser;

/** Turns curated spellings into automaton patterns. */
final class Patterns {

    private Patterns() {}

    /** The primary normalised form of {@code spelling}, as code points. */
    static int[] of(String spelling, Normaliser normaliser) {
        return normaliser.normalise(spelling).getFirst().text().codePoints().toArray();
    }
}
