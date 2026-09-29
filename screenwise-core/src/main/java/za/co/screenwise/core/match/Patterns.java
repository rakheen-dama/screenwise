package za.co.screenwise.core.match;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import za.co.screenwise.core.normalise.NormalisedText;
import za.co.screenwise.core.normalise.Normaliser;
import za.co.screenwise.core.normalise.Words;

/** Turns curated spellings into automaton patterns. */
final class Patterns {

    private Patterns() {}

    /**
     * {@code codePoints}, the primary form of one field of an entry, when it is not empty.
     *
     * @param field names the field and never its value, such as {@code variant 2}
     * @throws IllegalArgumentException naming the entry and the field, if it is empty
     */
    static int[] nonEmpty(int[] codePoints, String id, String field) {
        if (codePoints.length == 0) {
            throw new IllegalArgumentException("entry " + id + ", " + field + ", normalises to nothing");
        }
        return codePoints;
    }

    /** The primary normalised form of {@code spelling}, as code points. */
    static int[] of(String spelling, Normaliser normaliser) {
        return normaliser.normalise(spelling).getFirst().text().codePoints().toArray();
    }

    /** The primary normalised form of {@code spelling} with everything between its words removed. */
    static int[] flat(String spelling, Normaliser normaliser) {
        return flat(normaliser.normalise(spelling).getFirst());
    }

    /**
     * Every distinct reading of {@code spelling}, as code points: first its primary form, the spelling
     * as curated; then the derived readings, run together, without its marks (as the normaliser's
     * diacritics step drops them), and both. Running together drops only spaces and punctuation: a
     * spelling holding any other code point outside its words, an emoji or a symbol, is never run
     * together, since dropping it would widen the spelling to its words alone. A derived reading that
     * is empty or equals an earlier one is left out, so a single word without marks has one reading.
     */
    static List<int[]> readings(String spelling, Normaliser normaliser) {
        NormalisedText primary = normaliser.normalise(spelling).getFirst();
        NormalisedText withoutMarks = normaliser.withoutMarks(primary);
        List<int[]> readings = new ArrayList<>(4);
        readings.add(primary.text().codePoints().toArray());
        addDerived(readings, runTogether(primary));
        addDerived(readings, withoutMarks.text().codePoints().toArray());
        addDerived(readings, runTogether(withoutMarks));
        return readings;
    }

    private static void addDerived(List<int[]> readings, int[] codePoints) {
        if (codePoints.length == 0) {
            return;
        }
        for (int[] reading : readings) {
            if (Arrays.equals(reading, codePoints)) {
                return;
            }
        }
        readings.add(codePoints);
    }

    /** {@code text} with the spaces and punctuation between its words removed; empty when it holds anything else. */
    private static int[] runTogether(NormalisedText text) {
        for (int i = 0; i < text.length(); i++) {
            int codePoint = text.codePointAt(i);
            if (!Words.isWordCodePoint(codePoint) && !isSpaceOrPunctuation(codePoint)) {
                return new int[0];
            }
        }
        return flat(text);
    }

    private static boolean isSpaceOrPunctuation(int codePoint) {
        return switch (Character.getType(codePoint)) {
            case Character.SPACE_SEPARATOR,
                    Character.CONNECTOR_PUNCTUATION,
                    Character.DASH_PUNCTUATION,
                    Character.START_PUNCTUATION,
                    Character.END_PUNCTUATION,
                    Character.INITIAL_QUOTE_PUNCTUATION,
                    Character.FINAL_QUOTE_PUNCTUATION,
                    Character.OTHER_PUNCTUATION -> true;
            default -> false;
        };
    }

    private static int[] flat(NormalisedText text) {
        StringBuilder words = new StringBuilder();
        Words.forEach(text, (start, end) -> {
            for (int i = start; i < end; i++) {
                words.appendCodePoint(text.codePointAt(i));
            }
        });
        return words.codePoints().toArray();
    }
}
