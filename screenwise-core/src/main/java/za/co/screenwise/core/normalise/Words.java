package za.co.screenwise.core.normalise;

/**
 * Word boundaries in a normalised candidate: a word is a maximal run of letters, digits and
 * combining marks. Spans are code-point indexes, end exclusive.
 */
// SKELETON: completed by T-024 (tokeniser: apostrophes and hyphens inside words, emoji tokens)
public final class Words {

    /** Receives each word's span. */
    @FunctionalInterface
    public interface Spans {
        void word(int start, int end);
    }

    private Words() {}

    /** Reports every word of {@code text}, in order. */
    public static void forEach(NormalisedText text, Spans spans) {
        int start = -1;
        for (int i = 0; i < text.length(); i++) {
            boolean word = isWordCodePoint(text.codePointAt(i));
            if (word && start < 0) {
                start = i;
            } else if (!word && start >= 0) {
                spans.word(start, i);
                start = -1;
            }
        }
        if (start >= 0) {
            spans.word(start, text.length());
        }
    }

    /** Returns true when {@code [start, end)} has no word code point directly before or after it. */
    public static boolean isWholeWord(NormalisedText text, int start, int end) {
        return (start == 0 || !isWordCodePoint(text.codePointAt(start - 1)))
                && (end == text.length() || !isWordCodePoint(text.codePointAt(end)));
    }

    /** Returns true when every word code point of {@code text} lies inside {@code [start, end)}. */
    public static boolean noWordsOutside(NormalisedText text, int start, int end) {
        for (int i = 0; i < text.length(); i++) {
            if ((i < start || i >= end) && isWordCodePoint(text.codePointAt(i))) {
                return false;
            }
        }
        return true;
    }

    static boolean isWordCodePoint(int codePoint) {
        return Character.isLetterOrDigit(codePoint) || isMark(codePoint);
    }

    static boolean isMark(int codePoint) {
        int type = Character.getType(codePoint);
        return type == Character.NON_SPACING_MARK
                || type == Character.ENCLOSING_MARK
                || type == Character.COMBINING_SPACING_MARK;
    }
}
