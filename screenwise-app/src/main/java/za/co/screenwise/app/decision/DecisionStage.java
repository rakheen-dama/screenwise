package za.co.screenwise.app.decision;

/**
 * The stage that produced a decision's current verdict (docs/design/03-api.md). Constant names are
 * part of the API: rename none of them.
 */
public enum DecisionStage {
    /** The synchronous first call, {@code POST /v1/screen}. */
    SCREEN,
    /** The LLM tier, {@code POST /v1/decisions/{id}/deep-review}. */
    DEEP_REVIEW,
    /** A reviewer in the admin console. */
    HUMAN_REVIEW
}
