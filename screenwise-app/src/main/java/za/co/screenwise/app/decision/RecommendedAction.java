package za.co.screenwise.app.decision;

/**
 * What the service suggests the client do with a decision (docs/design/03-api.md). The client may
 * choose otherwise. Constant names are part of the API: rename none of them.
 */
public enum RecommendedAction {
    /** The verdict is final. */
    NONE,
    /** Worth the second call, {@code POST /v1/decisions/{id}/deep-review}. */
    DEEP_REVIEW,
    /** A human reviewer has the item; poll {@code GET /v1/decisions/{id}} for the outcome. */
    HUMAN_REVIEW
}
