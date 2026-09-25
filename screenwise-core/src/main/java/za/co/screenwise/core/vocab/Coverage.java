package za.co.screenwise.core.vocab;

/**
 * How many of the input's words the benign vocabulary recognises.
 *
 * @param words words in the primary candidate
 * @param known how many of them are known benign
 */
// SKELETON: completed by T-024 (unknown-token count and longest unknown token)
public record Coverage(int words, int known) {

    /**
     * Validates the counts.
     *
     * @throws IllegalArgumentException if a count is negative or more words are known than exist
     */
    public Coverage {
        if (words < 0 || known < 0 || known > words) {
            throw new IllegalArgumentException("coverage needs 0 <= known <= words");
        }
    }

    /**
     * The share of words known, in [0, 1]. Text with no words scores 0: the engine has recognised
     * nothing, so it must not be confident.
     */
    public double ratio() {
        return words == 0 ? 0.0 : (double) known / words;
    }
}
