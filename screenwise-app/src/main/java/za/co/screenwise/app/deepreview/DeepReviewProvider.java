package za.co.screenwise.app.deepreview;

/**
 * An LLM (or a stand-in) that reviews one decision. Implementations may be slow and may fail;
 * {@link DeepReviewService} turns any exception into ESCALATED. Only code in a provider's own
 * package may use a vendor SDK (ADR 0005).
 */
public interface DeepReviewProvider {

    /** Stored with every review, for example {@code anthropic}. */
    String name();

    /** The model id, stored with every review so a verdict can be traced to what produced it. */
    String model();

    /**
     * Reviews one REVIEW decision. Never called for a restricted-name hit.
     *
     * @throws RuntimeException on any failure, including a timeout or invalid output
     */
    DeepReviewOutcome review(DeepReviewRequest request);
}
