package za.co.screenwise.core.normalise;

import java.util.List;

/**
 * Reads digits and symbols as the letters they stand in for. Some are ambiguous ({@code 1} is
 * {@code i} or {@code l}), so there are several readings. Matching is whole-word, so readings are
 * worked out per word and a candidate yields at most {@value #MAX_READINGS} of them: every
 * ambiguous position at its first reading, every one at its second, and, for a word with two or
 * more ambiguous positions, the two mixed readings of its first two positions. Each word gets all
 * of its readings whatever stands before it.
 *
 * <p>The digit-only rule: a word made of digits alone is never folded. {@code 2024} is a year and
 * {@code 3 5 7} is three numbers, while {@code zzb4d} and {@code $$$} are spellings.
 */
final class Leet {

    static final int MAX_READINGS = 4;

    private Leet() {}

    /** Every reading of {@code text} other than itself, at most {@code limit} of them, in priority order. */
    static List<NormalisedText> readings(NormalisedText text, int limit) {
        if (!hasFoldable(text)) {
            return List.of();
        }
        int length = text.length();
        int[] first = new int[length];
        int[] second = new int[length];
        int[] rank = new int[length];
        int readings = markFoldable(text, first, second, rank);
        if (readings == 0) {
            return List.of();
        }
        int count = Math.min(readings, limit);
        NormalisedText[] result = new NormalisedText[count];
        for (int reading = 0; reading < count; reading++) {
            int[] codePoints = new int[length];
            for (int i = 0; i < length; i++) {
                int letter = first[i];
                if (second[i] != 0 && takesSecond(reading, rank[i])) {
                    letter = second[i];
                }
                codePoints[i] = letter != 0 ? letter : text.codePointAt(i);
            }
            result[reading] = new NormalisedText(
                    codePoints, text.originalStarts(), text.originalEnds(), text.steps() | Step.LEET.bit());
        }
        return List.of(result);
    }

    /**
     * Reading 0 is all first readings and reading 1 all second readings; readings 2 and 3 flip the
     * first and the second ambiguous position of each word respectively.
     */
    private static boolean takesSecond(int reading, int rank) {
        return switch (reading) {
            case 1 -> true;
            case 2 -> rank == 0;
            case 3 -> rank == 1;
            default -> false;
        };
    }

    /**
     * Fills the readings of every foldable position inside a word that is not digits only, and the
     * rank of each ambiguous position inside its word; returns how many readings the text has,
     * 0 when nothing folds.
     */
    private static int markFoldable(NormalisedText text, int[] first, int[] second, int[] rank) {
        int readings = 0;
        int i = 0;
        while (i < text.length()) {
            if (!Separators.isWordCodePoint(text.codePointAt(i))) {
                i++;
                continue;
            }
            int end = i;
            boolean digitsOnly = true;
            while (end < text.length() && Separators.isWordCodePoint(text.codePointAt(end))) {
                digitsOnly &= Character.isDigit(text.codePointAt(end));
                end++;
            }
            if (!digitsOnly) {
                int ambiguous = 0;
                boolean foldable = false;
                for (int j = i; j < end; j++) {
                    int codePoint = text.codePointAt(j);
                    first[j] = firstReading(codePoint);
                    second[j] = secondReading(codePoint);
                    foldable |= first[j] != 0;
                    if (second[j] != 0) {
                        rank[j] = ambiguous++;
                    }
                }
                int wordReadings = !foldable ? 0 : ambiguous == 0 ? 1 : ambiguous == 1 ? 2 : MAX_READINGS;
                readings = Math.max(readings, wordReadings);
            }
            i = end;
        }
        return readings;
    }

    /** A plain name has nothing to fold: no arrays for it. */
    private static boolean hasFoldable(NormalisedText text) {
        for (int i = 0; i < text.length(); i++) {
            if (firstReading(text.codePointAt(i)) != 0) {
                return true;
            }
        }
        return false;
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
