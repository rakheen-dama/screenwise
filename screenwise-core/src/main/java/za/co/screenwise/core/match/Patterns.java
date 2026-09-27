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
     * diacritics step drops them), and both. A derived reading that is empty or equals an earlier one
     * is left out, so a single word without marks has one reading.
     */
    static List<int[]> readings(String spelling, Normaliser normaliser) {
        NormalisedText primary = normaliser.normalise(spelling).getFirst();
        NormalisedText withoutMarks = normaliser.withoutMarks(primary);
        List<int[]> readings = new ArrayList<>(4);
        readings.add(primary.text().codePoints().toArray());
        addDerived(readings, flat(primary));
        addDerived(readings, withoutMarks.text().codePoints().toArray());
        addDerived(readings, flat(withoutMarks));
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
