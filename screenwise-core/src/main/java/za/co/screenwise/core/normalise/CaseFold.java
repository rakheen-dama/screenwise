package za.co.screenwise.core.normalise;

import java.text.Normalizer;
import java.util.Locale;
import org.jspecify.annotations.Nullable;

/**
 * The canonical form every candidate has: presentation characters removed, then per combining
 * sequence NFKD, confusable folding, {@link Locale#ROOT} lower case, confusable folding again and
 * NFC. NFKD followed by NFC is NFKC. Folding runs on decomposed text so the base of a composed
 * letter is seen, and it runs before and after case folding so an uppercase look-alike maps to the
 * uppercase letter, and a look-alike that only exists in lower case still folds once the case is
 * settled (Greek {@code Σ} lowers to {@code σ}, which reads as {@code o}).
 *
 * <p>Steps run per combining sequence (a code point and the marks after it) because composition
 * only happens inside one; every output code point maps back to its whole sequence.
 */
final class CaseFold {

    private CaseFold() {}

    /** The primary candidate of raw input. */
    static NormalisedText ofRaw(String text) {
        int count = text.codePointCount(0, text.length());
        int[] codePoints = new int[count];
        int[] starts = new int[count];
        int[] ends = new int[count];
        for (int i = 0, at = 0; i < count; i++) {
            codePoints[i] = text.codePointAt(at);
            starts[i] = i;
            ends[i] = i + 1;
            at += Character.charCount(codePoints[i]);
        }
        return fold(codePoints, starts, ends, 0);
    }

    /** {@code text} in canonical form: {@code text} itself when it already is. */
    static NormalisedText canonical(NormalisedText text) {
        if (isCanonicalAscii(text)) {
            return text;
        }
        NormalisedText folded = fold(text.codePoints(), text.originalStarts(), text.originalEnds(), text.steps());
        return folded.text().equals(text.text()) ? text : folded;
    }

    private static boolean isCanonicalAscii(NormalisedText text) {
        for (int i = 0; i < text.length(); i++) {
            int codePoint = text.codePointAt(i);
            if (codePoint >= 0x80 || (codePoint >= 'A' && codePoint <= 'Z')) {
                return false;
            }
        }
        return true;
    }

    private static NormalisedText fold(int[] original, int[] starts, int[] ends, int steps) {
        int count = original.length;
        TextBuilder out = new TextBuilder(count);
        int start = 0;
        while (start < count) {
            if (Presentation.isRemovable(original[start])) {
                start++;
                continue;
            }
            int end = start + 1;
            while (end < count && (Words.isMark(original[end]) || Presentation.isRemovable(original[end]))) {
                end++;
            }
            int first = original[start];
            int spanStart = starts[start];
            int spanEnd = ends[end - 1];
            if (end == start + 1 && first < 0x80) {
                // ASCII is already canonical but for case, and its lower case is ASCII: skip the allocation.
                out.add(first >= 'A' && first <= 'Z' ? first + ('a' - 'A') : first, spanStart, spanEnd);
            } else {
                String normalised = foldSequence(original, start, end);
                for (int at = 0; at < normalised.length(); ) {
                    int codePoint = normalised.codePointAt(at);
                    out.add(codePoint, spanStart, spanEnd);
                    at += Character.charCount(codePoint);
                }
            }
            start = end;
        }
        return out.toText(steps);
    }

    private static String foldSequence(int[] original, int start, int end) {
        StringBuilder sequence = new StringBuilder(end - start);
        for (int i = start; i < end; i++) {
            if (!Presentation.isRemovable(original[i])) {
                sequence.appendCodePoint(original[i]);
            }
        }
        String decomposed = Normalizer.normalize(sequence, Normalizer.Form.NFKD);
        String lowered = foldConfusables(decomposed, false).toLowerCase(Locale.ROOT);
        return Normalizer.normalize(foldConfusables(lowered, true), Normalizer.Form.NFC);
    }

    /** Folds every confusable in {@code text}; returns {@code text} itself when there is none. */
    private static String foldConfusables(String text, boolean lowerCaseTargets) {
        @Nullable StringBuilder folded = null;
        for (int at = 0; at < text.length(); ) {
            int codePoint = text.codePointAt(at);
            int target = Confusables.fold(codePoint);
            if (target != codePoint) {
                if (folded == null) {
                    folded = new StringBuilder(text.length()).append(text, 0, at);
                }
                if (lowerCaseTargets && target >= 'A' && target <= 'Z') {
                    target += 'a' - 'A';
                }
                folded.appendCodePoint(target);
            } else if (folded != null) {
                folded.appendCodePoint(codePoint);
            }
            at += Character.charCount(codePoint);
        }
        return folded == null ? text : folded.toString();
    }
}
