package za.co.screenwise.core.normalise;

/**
 * Undoes letters split by punctuation or spaces. Two candidates:
 *
 * <ul>
 *   <li>{@link #joined}: punctuation and symbols between two word code points are deleted
 *       ({@code zz-bad-word} reads {@code zzbadword}), and a run of two or more whitespace-separated
 *       words of at most two code points each is joined ({@code z z b a d w o r d society} reads
 *       {@code zzbadword society}). Leet symbols count as word code points so {@code z z b @ d}
 *       joins and the leet step can read it. Other words keep their spaces, so whole-word matching
 *       still works inside a longer name.
 *   <li>{@link #flat}: every non-word code point removed, spaces included. It catches a term
 *       spaced out as the whole input ({@code zz brand}) and comes last, so the cap drops it first.
 * </ul>
 */
final class Separators {

    private static final int SHORT_WORD = 2;

    private Separators() {}

    /** The joined candidate, or {@code text} itself when nothing joins. */
    static NormalisedText joined(NormalisedText text) {
        return withShortWordsJoined(withoutPunctuationInsideWords(text));
    }

    /** The flat candidate, or {@code text} itself when it has no separator or nothing else. */
    static NormalisedText flat(NormalisedText text) {
        boolean[] drop = new boolean[text.length()];
        int dropped = 0;
        for (int i = 0; i < text.length(); i++) {
            if (!isWordCodePoint(text.codePointAt(i))) {
                drop[i] = true;
                dropped++;
            }
        }
        return dropped == 0 || dropped == text.length() ? text : without(text, drop, Step.FLAT.bit());
    }

    /** Deletes every run of non-word, non-space code points that has a word code point on both sides. */
    private static NormalisedText withoutPunctuationInsideWords(NormalisedText text) {
        boolean[] drop = new boolean[text.length()];
        boolean changed = false;
        int i = 0;
        while (i < text.length()) {
            if (isWordCodePoint(text.codePointAt(i)) || isSpace(text.codePointAt(i))) {
                i++;
                continue;
            }
            int end = i + 1;
            while (end < text.length() && !isWordCodePoint(text.codePointAt(end)) && !isSpace(text.codePointAt(end))) {
                end++;
            }
            if (i > 0
                    && isWordCodePoint(text.codePointAt(i - 1))
                    && end < text.length()
                    && isWordCodePoint(text.codePointAt(end))) {
                for (int j = i; j < end; j++) {
                    drop[j] = true;
                }
                changed = true;
            }
            i = end;
        }
        return changed ? without(text, drop, 0) : text;
    }

    /** Deletes the spaces between consecutive short words; punctuation between them breaks the run. */
    private static NormalisedText withShortWordsJoined(NormalisedText text) {
        boolean[] drop = new boolean[text.length()];
        boolean changed = false;
        int previousShortEnd = -1;
        int i = 0;
        while (i < text.length()) {
            int codePoint = text.codePointAt(i);
            if (isSpace(codePoint)) {
                i++;
            } else if (!isWordCodePoint(codePoint)) {
                previousShortEnd = -1;
                i++;
            } else {
                int end = i + 1;
                while (end < text.length() && isWordCodePoint(text.codePointAt(end))) {
                    end++;
                }
                boolean isShort = end - i <= SHORT_WORD;
                if (isShort && previousShortEnd >= 0) {
                    for (int j = previousShortEnd; j < i; j++) {
                        drop[j] = true;
                    }
                    changed = true;
                }
                previousShortEnd = isShort ? end : -1;
                i = end;
            }
        }
        return changed ? without(text, drop, 0) : text;
    }

    private static NormalisedText without(NormalisedText text, boolean[] drop, int kind) {
        TextBuilder out = new TextBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            if (!drop[i]) {
                out.add(text, i);
            }
        }
        return out.toText(text.steps() | Step.SEPARATORS.bit() | kind);
    }

    static boolean isWordCodePoint(int codePoint) {
        return Words.isWordCodePoint(codePoint) || Leet.isSymbol(codePoint);
    }

    private static boolean isSpace(int codePoint) {
        return Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint);
    }
}
