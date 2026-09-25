package za.co.screenwise.app.deepreview;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Escalates everything, deterministically and without the network. Active only with {@code
 * screenwise.deep-review.provider=fake}, which only the {@code e2e} profile sets.
 */
@Component
@ConditionalOnProperty(name = "screenwise.deep-review.provider", havingValue = "fake")
final class FakeDeepReviewProvider implements DeepReviewProvider {

    static final String RATIONALE = "The fake provider escalates every item to a human reviewer.";

    @Override
    public String name() {
        return "fake";
    }

    @Override
    public String model() {
        return "fake-escalate-all";
    }

    @Override
    public DeepReviewOutcome review(DeepReviewRequest request) {
        return new DeepReviewOutcome(DeepReviewOutcome.Verdict.ESCALATED, RATIONALE);
    }
}
