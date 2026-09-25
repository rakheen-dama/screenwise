package za.co.screenwise.app.decision;

import za.co.screenwise.core.engine.Verdict;

/**
 * A decision's verdict as the API reports it: the first call's {@link Verdict}, or {@link
 * #ESCALATED} once deep review has sent the item to the human queue. ESCALATED belongs to the LLM
 * tier, so it is not a core verdict. Constant names are part of the API: rename none of them.
 */
public enum DecisionVerdict {
    ALLOW,
    BLOCK,
    REVIEW,
    ESCALATED;

    /** The API verdict for a first-call verdict. */
    public static DecisionVerdict of(Verdict verdict) {
        return switch (verdict) {
            case ALLOW -> ALLOW;
            case BLOCK -> BLOCK;
            case REVIEW -> REVIEW;
        };
    }

    /** What the client may do next: ask for deep review of a REVIEW, await a human for an ESCALATED. */
    RecommendedAction recommendedAction() {
        return switch (this) {
            case ALLOW, BLOCK -> RecommendedAction.NONE;
            case REVIEW -> RecommendedAction.DEEP_REVIEW;
            case ESCALATED -> RecommendedAction.HUMAN_REVIEW;
        };
    }
}
