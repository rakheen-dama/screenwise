package za.co.screenwise.core.policy;

import za.co.screenwise.core.engine.Checks;
import za.co.screenwise.core.engine.Verdict;

/**
 * The two thresholds a policy profile puts on a combined score (docs/design/09-policy-profiles.md).
 * A score above {@code review} sends the category to REVIEW and a score above {@code block} blocks;
 * a score at a threshold takes the lenient side. Scores never exceed 1.0, so a threshold of 1.0 never
 * fires: {@link #PASS} is a category the profile ignores, and {@link #reviewAbove} a category it
 * reviews but never blocks.
 *
 * @param review reviews above this, in [0, 1]; {@code -0.0} is stored as {@code 0.0}
 * @param block blocks above this, in [review, 1]
 */
public record Thresholds(double review, double block) {

    /** Never reviews and never blocks. */
    public static final Thresholds PASS = new Thresholds(1.0, 1.0);

    /**
     * Validates the components.
     *
     * @throws IllegalArgumentException if a threshold is outside [0, 1] or NaN, or review is above
     *     block
     */
    public Thresholds {
        review = Checks.unitInterval(review, "review");
        block = Checks.unitInterval(block, "block");
        if (review > block) {
            throw new IllegalArgumentException("review must not be above block");
        }
    }

    /** Reviews above {@code review} and blocks above {@code block}. */
    public static Thresholds of(double review, double block) {
        return new Thresholds(review, block);
    }

    /** Reviews above {@code review} and never blocks. */
    public static Thresholds reviewAbove(double review) {
        return new Thresholds(review, 1.0);
    }

    /** What this category's score alone would decide. */
    public Verdict verdictFor(double score) {
        if (score > block) {
            return Verdict.BLOCK;
        }
        return score > review ? Verdict.REVIEW : Verdict.ALLOW;
    }
}
