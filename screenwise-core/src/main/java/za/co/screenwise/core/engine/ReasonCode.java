package za.co.screenwise.core.engine;

/**
 * Why a policy profile reached its verdict, one code per ordered rule. API responses carry these
 * instead of matched terms or rules, so evaders learn nothing about what to change.
 *
 * <p>Constant names are part of the API: rename none of them. New codes are additive. Declaration
 * order is rule order and {@link ScreeningResult} relies on it; a new code goes where its rule sits.
 *
 * <p>See docs/design/09-policy-profiles.md, "Reason codes".
 */
public enum ReasonCode {
    /** Rule 1: the input matched the restricted-name list. */
    RESTRICTED_NAME,
    /** Rule 2: a SEVERE lexicon hit, exact or fuzzy. */
    LEXICON_SEVERE,
    /**
     * Rule 2: a universal lexicon entry's near miss on a word the benign vocabulary lists, which goes
     * to review instead of blocking (T-048). Only a REVIEW carries it.
     */
    LEXICON_NEAR_MISS,
    /** Rule 3: the input matches a past human decision, and the verdict follows it. */
    PAST_DECISION,
    /** Rule 4: a category's combined score crossed one of the profile's thresholds. */
    CATEGORY_THRESHOLD,
    /** Rule 5: benign coverage is low and no model is confident. */
    UNCERTAIN
}
