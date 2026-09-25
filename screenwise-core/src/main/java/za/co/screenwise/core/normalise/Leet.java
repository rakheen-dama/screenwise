package za.co.screenwise.core.normalise;

import java.util.List;

/**
 * Reads digits and symbols as the letters they stand in for. Some are ambiguous ({@code 1} is
 * {@code i} or {@code l}), so there may be several readings; they are enumerated in binary order
 * with the first reading first, and only the first {@value #VARYING} ambiguous positions vary, later
 * ones take their first reading, so a candidate yields at most {@value #MAX_READINGS} readings.
 *
 * <p>The number-only rule: a word (letters, digits, marks and the table's symbols) without a letter
 * is never folded. {@code 2024} is a year, {@code 3 5 7} is three numbers, {@code zzb4d} is a word.
 */
final class Leet {

    private static final int VARYING = 2;
    static final int MAX_READINGS = 1 << VARYING;

    private Leet() {}

    /** Every reading of {@code text} other than itself, at most {@code limit} of them, in priority order. */
    static List<NormalisedText> readings(NormalisedText text, int limit) {
        int length = text.length();
        int[] first = new int[length];
        int[] second = new int[length];
        int ambiguous = markFoldable(text, first, second);
        if (ambiguous < 0) {
            return List.of();
        }
        int count = Math.min(Math.min(1 << Math.min(ambiguous, VARYING), MAX_READINGS), limit);
        NormalisedText[] readings = new NormalisedText[count];
        for (int reading = 0; reading < count; reading++) {
            int[] codePoints = new int[length];
            int varying = 0;
            for (int i = 0; i < length; i++) {
                int letter = first[i];
                if (second[i] != 0) {
                    if (varying < VARYING && (reading & (1 << varying)) != 0) {
                        letter = second[i];
                    }
                    varying++;
                }
                codePoints[i] = letter != 0 ? letter : text.codePointAt(i);
            }
            readings[reading] = new NormalisedText(
                    codePoints, text.originalStarts(), text.originalEnds(), text.steps() | Step.LEET.bit());
        }
        return List.of(readings);
    }

    /**
     * Fills the readings of every foldable position inside a word that has a letter; returns the
     * number of ambiguous positions, or -1 when nothing folds.
     */
    private static int markFoldable(NormalisedText text, int[] first, int[] second) {
        int foldable = 0;
        int ambiguous = 0;
        int i = 0;
        while (i < text.length()) {
            if (!Separators.isWordCodePoint(text.codePointAt(i))) {
                i++;
                continue;
            }
            int end = i;
            boolean hasLetter = false;
            while (end < text.length() && Separators.isWordCodePoint(text.codePointAt(end))) {
                hasLetter |= Character.isLetter(text.codePointAt(end));
                end++;
            }
            if (hasLetter) {
                for (int j = i; j < end; j++) {
                    int codePoint = text.codePointAt(j);
                    first[j] = firstReading(codePoint);
                    second[j] = secondReading(codePoint);
                    if (first[j] != 0) {
                        foldable++;
                    }
                    if (second[j] != 0) {
                        ambiguous++;
                    }
                }
            }
            i = end;
        }
        return foldable == 0 ? -1 : ambiguous;
    }

    /** True for the symbols the table reads as letters; they count as word code points. */
    static boolean isSymbol(int codePoint) {
        return codePoint == '@' || codePoint == '$' || codePoint == '|' || codePoint == '+';
    }

    private static int firstReading(int codePoint) {
        return switch (codePoint) {
            case '0' -> 'o';
            case '1', '|' -> 'i';
            case '3' -> 'e';
            case '4', '@' -> 'a';
            case '5', '$' -> 's';
            case '7', '+' -> 't';
            case '8' -> 'b';
            case '9' -> 'g';
            default -> 0;
        };
    }

    private static int secondReading(int codePoint) {
        return codePoint == '1' || codePoint == '|' ? 'l' : 0;
    }
}
