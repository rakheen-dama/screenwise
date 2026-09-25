package za.co.screenwise.app.deepreview;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Keeps reviews in memory; records which client ids it was asked with. */
final class FakeDeepReviewRepository implements DeepReviewRepository {

    final List<DeepReviewRecord> recorded = Collections.synchronizedList(new ArrayList<>());
    final List<String> findClientIds = Collections.synchronizedList(new ArrayList<>());

    @Override
    public Optional<DeepReviewOutcome> find(UUID decisionId, String clientId) {
        findClientIds.add(clientId);
        return recorded.stream()
                .filter(review -> review.decisionId().equals(decisionId)
                        && review.clientId().equals(clientId))
                .findFirst()
                .map(DeepReviewRecord::outcome);
    }

    @Override
    public void record(DeepReviewRecord review) {
        recorded.add(review);
    }
}
