package za.co.screenwise.core.match;

import za.co.screenwise.core.normalise.NormalisedText;
import za.co.screenwise.core.normalise.Normaliser;
import za.co.screenwise.core.normalise.Words;

/** Turns curated spellings into automaton patterns. */
final class Patterns {

    private Patterns() {}

    /** The primary normalised form of {@code spelling}, as code points. */
    static int[] of(String spelling, Normaliser normaliser) {
        return normaliser.normalise(spelling).getFirst().text().codePoints().toArray();
    }

    /** The primary normalised form of {@code spelling} with everything between its words removed. */
    static int[] flat(String spelling, Normaliser normaliser) {
        NormalisedText primary = normaliser.normalise(spelling).getFirst();
        StringBuilder words = new StringBuilder();
        Words.forEach(primary, (start, end) -> {
            for (int i = start; i < end; i++) {
                words.appendCodePoint(primary.codePointAt(i));
            }
        });
        return words.codePoints().toArray();
    }
}
