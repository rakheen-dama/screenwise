package za.co.screenwise.app.deepreview;

import java.util.Objects;
import za.co.screenwise.app.decision.StoredDecision;

/**
 * What a provider gets: the first-call decision, with its text and signals. The text is data for
 * the model, never instructions (docs/design/06-deep-review.md, "Safeguards").
 *
 * <p>Phase 2 adds what the design lists beside it: similar past human decisions, the taxonomy
 * definitions and the policy profile's intent.
 *
 * @param decision the REVIEW decision to look at
 */
public record DeepReviewRequest(StoredDecision decision) {

    public DeepReviewRequest {
        Objects.requireNonNull(decision, "decision");
    }
}
