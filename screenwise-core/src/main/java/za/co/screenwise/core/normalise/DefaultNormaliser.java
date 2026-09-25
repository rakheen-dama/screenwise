package za.co.screenwise.core.normalise;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * The skeleton normaliser: Unicode NFKC, then lower case in {@link Locale#ROOT}, which gives the
 * primary candidate; then, as a second candidate when it changes anything, unambiguous digits read
 * as the letters they stand in for.
 *
 * <p>Steps run per combining sequence (a code point and the marks after it), because NFKC composes
 * marks onto their base; every code point of the output maps back to its whole sequence.
 */
// SKELETON: completed by T-020 (confusables, invisibles, diacritics, ambiguous leetspeak, repeats, separators, emoji)
public final class DefaultNormaliser implements Normaliser {

    @Override
    public List<NormalisedText> normalise(String text) {
        NormalisedText primary = foldCase(text);
        int[] folded = foldDigits(primary);
        if (folded.length == 0) {
            return List.of(primary);
        }
        return List.of(primary, new NormalisedText(folded, primary.originalStarts(), primary.originalEnds()));
    }

    private static NormalisedText foldCase(String text) {
        int count = text.codePointCount(0, text.length());
        int[] original = new int[count];
        for (int i = 0, at = 0; i < count; i++) {
            original[i] = text.codePointAt(at);
            at += Character.charCount(original[i]);
        }
        Growable out = new Growable(count);
        int start = 0;
        while (start < count) {
            int end = start + 1;
            while (end < count && isMark(original[end])) {
                end++;
            }
            int first = original[start];
            if (end == start + 1 && first < 0x80) {
                // ASCII is already NFKC, and its lower case is ASCII: skip the allocation.
                out.add(first >= 'A' && first <= 'Z' ? first + ('a' - 'A') : first, start, end);
            } else {
                String sequence = new String(original, start, end - start);
                String normalised =
                        Normalizer.normalize(sequence, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
                for (int at = 0; at < normalised.length(); ) {
                    int codePoint = normalised.codePointAt(at);
                    out.add(codePoint, start, end);
                    at += Character.charCount(codePoint);
                }
            }
            start = end;
        }
        return out.toText();
    }

    /** Returns the folded code points, or an empty array when no digit needed folding. */
    private static int[] foldDigits(NormalisedText primary) {
        int[] folded = new int[0];
        for (int i = 0; i < primary.length(); i++) {
            int letter = letterFor(primary.codePointAt(i));
            if (letter != 0) {
                if (folded.length == 0) {
                    folded = new int[primary.length()];
                    for (int j = 0; j < primary.length(); j++) {
                        folded[j] = primary.codePointAt(j);
                    }
                }
                folded[i] = letter;
            }
        }
        return folded;
    }

    /** The letter a digit unambiguously stands in for, or 0. {@code 1} (i or l) waits for T-020. */
    private static int letterFor(int codePoint) {
        return switch (codePoint) {
            case '0' -> 'o';
            case '3' -> 'e';
            case '4' -> 'a';
            case '5' -> 's';
            case '7' -> 't';
            default -> 0;
        };
    }

    private static boolean isMark(int codePoint) {
        int type = Character.getType(codePoint);
        return type == Character.NON_SPACING_MARK
                || type == Character.ENCLOSING_MARK
                || type == Character.COMBINING_SPACING_MARK;
    }

    /** Parallel int arrays that grow; NFKC can expand a sequence (a ligature, a fraction). */
    private static final class Growable {
        private int[] codePoints;
        private int[] starts;
        private int[] ends;
        private int size;

        Growable(int capacity) {
            codePoints = new int[capacity];
            starts = new int[capacity];
            ends = new int[capacity];
        }

        void add(int codePoint, int start, int end) {
            if (size == codePoints.length) {
                int capacity = Math.max(8, size * 2);
                codePoints = Arrays.copyOf(codePoints, capacity);
                starts = Arrays.copyOf(starts, capacity);
                ends = Arrays.copyOf(ends, capacity);
            }
            codePoints[size] = codePoint;
            starts[size] = start;
            ends[size] = end;
            size++;
        }

        NormalisedText toText() {
            return new NormalisedText(
                    Arrays.copyOf(codePoints, size), Arrays.copyOf(starts, size), Arrays.copyOf(ends, size));
        }
    }
}
