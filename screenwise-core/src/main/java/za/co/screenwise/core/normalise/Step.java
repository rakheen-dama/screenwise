package za.co.screenwise.core.normalise;

/**
 * The lossy steps that derive extra candidates from the primary one, in the order the pipeline
 * applies them. A candidate records which of them produced it, so a matcher can weigh a hit found
 * only in a derived candidate.
 */
public enum Step {
    /** Combining marks dropped from Latin letters. */
    DIACRITICS(1),
    /** Punctuation inside a word deleted, spaced-out letters joined, or every separator removed. */
    SEPARATORS(2),
    /** A run of three or more of the same letter collapsed to one. */
    REPEATS(4),
    /** Digits and symbols read as the letters they stand in for. */
    LEET(8),
    /**
     * Every separator removed, so the whole input reads as one word. Not a step of its own but the
     * kind of {@link #SEPARATORS} candidate: always set with it, never alone. The lexicon matcher
     * needs it, because in a flat candidate a term can straddle two innocent words.
     */
    FLAT(16);

    private final int bit;

    Step(int bit) {
        this.bit = bit;
    }

    int bit() {
        return bit;
    }
}
