package za.co.screenwise.app.deepreview;

import java.util.Objects;
import za.co.screenwise.app.decision.StoredDecision;

/**
 * What a provider gets: the first-call decision, with its text and signals. The text is data for
 * the model, never instructions (docs/design/06-deep-review.md, "Safeguards").
 *
 * @param decision the REVIEW decision to look at
 */
// SKELETON: completed by Phase 2 (similar past decisions, taxonomy definitions, profile intent)
public record DeepReviewRequest(StoredDecision decision) {

    public DeepReviewRequest {
        Objects.requireNonNull(decision, "decision");
    }
}
