package za.co.screenwise.app.deepreview;

import java.util.Objects;
import za.co.screenwise.app.decision.DecisionVerdict;

/**
 * A provider's answer.
 *
 * @param verdict ALLOW or BLOCK when the model is sure, ESCALATED when a human must decide
 * @param rationale a short explanation for the client; must not quote the screened text
 */
public record DeepReviewOutcome(Verdict verdict, String rationale) {

    public DeepReviewOutcome {
        Objects.requireNonNull(verdict, "verdict");
        Objects.requireNonNull(rationale, "rationale");
    }

    /** What deep review can conclude. There is no REVIEW: an unsure model escalates. */
    public enum Verdict {
        ALLOW,
        BLOCK,
        ESCALATED;

        DecisionVerdict toDecisionVerdict() {
            return switch (this) {
                case ALLOW -> DecisionVerdict.ALLOW;
                case BLOCK -> DecisionVerdict.BLOCK;
                case ESCALATED -> DecisionVerdict.ESCALATED;
            };
        }
    }
}
