package za.co.screenwise.core.engine;

/**
 * The first call's answer, produced only by a policy profile (ADR 0002). REVIEW means the client may
 * ask for deep review. Deep review's own ESCALATED outcome belongs to the LLM tier, not here.
 *
 * <p>Constant names are part of the API: rename none of them. Declaration order carries no meaning;
 * strictness between verdicts is policy logic.
 *
 * <p>See docs/design/03-api.md and 09-policy-profiles.md.
 */
public enum Verdict {
    ALLOW,
    BLOCK,
    REVIEW
}
