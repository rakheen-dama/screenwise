package za.co.screenwise.core.normalise;

/**
 * Two segmentations of a normalised candidate, both as code-point spans, end exclusive.
 *
 * <ul>
 *   <li><b>Words</b> bound the matchers: a word is a maximal run of letters, digits and combining
 *       marks, so an apostrophe, a hyphen or an emoji ends it. A term glued to a possessive, a
 *       hyphenated word or an emoji ({@code zzbadword's}, {@code zzbadword-club}) is still a whole
 *       word.
 *   <li><b>Tokens</b> are what coverage counts: words joined by a single apostrophe or hyphen
 *       between two word code points ({@code o'brien}, {@code riverbank-runners}), so a name is
 *       looked up as the vocabulary lists it. Each emoji is a token of its own, and two regional
 *       indicators make one token (a flag).
 * </ul>
 */
public final class Words {

    /** Receives each word's span. */
    @FunctionalInterface
    public interface Spans {
        void word(int start, int end);
    }

    private static final int REGIONAL_INDICATOR_A = 0x1F1E6;
    private static final int REGIONAL_INDICATOR_Z = 0x1F1FF;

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

    /** Reports every token of {@code text}, in order. Nothing is allocated per token. */
    public static void forEachToken(NormalisedText text, Spans spans) {
        int i = 0;
        while (i < text.length()) {
            int codePoint = text.codePointAt(i);
            if (isWordCodePoint(codePoint)) {
                int end = i + 1;
                while (end < text.length()) {
                    if (isWordCodePoint(text.codePointAt(end))) {
                        end++;
                    } else if (isJoiner(text.codePointAt(end))
                            && end + 1 < text.length()
                            && isWordCodePoint(text.codePointAt(end + 1))) {
                        end += 2;
                    } else {
                        break;
                    }
                }
                spans.word(i, end);
                i = end;
            } else if (isRegionalIndicator(codePoint)
                    && i + 1 < text.length()
                    && isRegionalIndicator(text.codePointAt(i + 1))) {
                spans.word(i, i + 2);
                i += 2;
            } else {
                if (isEmoji(codePoint)) {
                    spans.word(i, i + 1);
                }
                i++;
            }
        }
    }

    /**
     * True for the code points that join words into one token: the apostrophes {@code '} and
     * {@code ’}, the hyphens {@code -} and {@code ‐}, and the en dash {@code –} that phone keyboards
     * put in place of a hyphen. Inside a token, only joiners are not word code points.
     */
    public static boolean isJoiner(int codePoint) {
        int canonical = canonicalJoiner(codePoint);
        return canonical == '\'' || canonical == '-';
    }

    /** True for either apostrophe. */
    public static boolean isApostrophe(int codePoint) {
        return canonicalJoiner(codePoint) == '\'';
    }

    /**
     * The ASCII form of a joiner ({@code ’} reads {@code '}; {@code ‐} and {@code –} read {@code -});
     * any other code point as it is.
     */
    public static int canonicalJoiner(int codePoint) {
        return switch (codePoint) {
            case '\u2019' -> '\'';
            case '\u2010', '\u2013' -> '-';
            default -> codePoint;
        };
    }

    /**
     * True when the token starting at {@code start} is an emoji (or a flag) rather than a run of
     * words. Unicode's {@code Extended_Pictographic} property decides, so it includes symbols such as
     * {@code ©}, {@code ★} and {@code ❤}.
     */
    public static boolean isEmojiToken(NormalisedText text, int start) {
        return isEmoji(text.codePointAt(start));
    }

    /** True when the whole of {@code text} is exactly one word: what a fuzzy lexicon spelling must be. */
    public static boolean isSingleWord(NormalisedText text) {
        int[] span = {-1, -1};
        forEach(text, (start, end) -> {
            span[0] = span[0] == -1 ? start : -2;
            span[1] = end;
        });
        return span[0] == 0 && span[1] == text.length();
    }

    /** True when the whole of {@code text} is exactly one token: what a vocabulary line must be. */
    public static boolean isSingleToken(NormalisedText text) {
        int[] span = {-1, -1};
        forEachToken(text, (start, end) -> {
            span[0] = span[0] == -1 ? start : -2;
            span[1] = end;
        });
        return span[0] == 0 && span[1] == text.length();
    }

    private static boolean isEmoji(int codePoint) {
        return Character.isExtendedPictographic(codePoint) || isRegionalIndicator(codePoint);
    }

    private static boolean isRegionalIndicator(int codePoint) {
        return codePoint >= REGIONAL_INDICATOR_A && codePoint <= REGIONAL_INDICATOR_Z;
    }

    /** True for the code points words are made of: letters, digits and combining marks. */
    public static boolean isWordCodePoint(int codePoint) {
        return Character.isLetterOrDigit(codePoint) || isMark(codePoint);
    }

    static boolean isMark(int codePoint) {
        int type = Character.getType(codePoint);
        return type == Character.NON_SPACING_MARK
                || type == Character.ENCLOSING_MARK
                || type == Character.COMBINING_SPACING_MARK;
    }
}
