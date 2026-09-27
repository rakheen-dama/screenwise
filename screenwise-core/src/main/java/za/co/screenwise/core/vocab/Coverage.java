package za.co.screenwise.core.vocab;

/**
 * How many of the input's tokens the benign vocabulary recognises. Tokens are those of {@link
 * za.co.screenwise.core.normalise.Words#forEachToken}, less the emoji no vocabulary lists (see
 * {@link VocabularyIndex}). The component is still called {@code words}; it counts tokens. The
 * longest unknown token is given by its length only: its text is screened content.
 *
 * @param words tokens counted in the primary candidate
 * @param known how many of them are known benign
 * @param longestUnknown code points in the longest unknown token; 0 exactly when every token is known
 */
public record Coverage(int words, int known, int longestUnknown) {

    /**
     * Validates the counts.
     *
     * @throws IllegalArgumentException if a count is negative, more tokens are known than exist, or
     *     {@code longestUnknown} is 0 while a token is unknown or positive while none is
     */
    public Coverage {
        if (words < 0 || known < 0 || known > words) {
            throw new IllegalArgumentException("coverage needs 0 <= known <= words");
        }
        if (longestUnknown < 0 || (longestUnknown > 0) != (known < words)) {
            throw new IllegalArgumentException("longestUnknown is positive exactly when a token is unknown");
        }
    }

    /** Tokens not known benign. */
    public int unknown() {
        return words - known;
    }

    /**
     * The share of tokens known, in [0, 1]. Text with no tokens scores 0: the engine has recognised
     * nothing, so it must not be confident.
     */
    public double ratio() {
        return words == 0 ? 0.0 : (double) known / words;
    }
}
