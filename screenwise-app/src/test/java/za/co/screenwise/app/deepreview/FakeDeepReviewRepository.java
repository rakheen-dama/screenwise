package za.co.screenwise.app.deepreview;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Keeps reviews in memory, one per client and decision as the unique index does; records which
 * client ids it was asked with.
 */
final class FakeDeepReviewRepository implements DeepReviewRepository {

    final List<DeepReviewRecord> recorded = Collections.synchronizedList(new ArrayList<>());
    final List<String> findClientIds = Collections.synchronizedList(new ArrayList<>());
    /** Runs at the start of {@link #record}, to stand in for a concurrent call committing first. */
    Runnable beforeRecord = () -> {};

    @Override
    public Optional<DeepReviewOutcome> find(UUID decisionId, String clientId) {
        findClientIds.add(clientId);
        return stored(decisionId, clientId);
    }

    private Optional<DeepReviewOutcome> stored(UUID decisionId, String clientId) {
        return recorded.stream()
                .filter(review -> review.decisionId().equals(decisionId)
                        && review.clientId().equals(clientId))
                .findFirst()
                .map(DeepReviewRecord::outcome);
    }

    @Override
    public DeepReviewOutcome record(DeepReviewRecord review) {
        beforeRecord.run();
        Optional<DeepReviewOutcome> earlier = stored(review.decisionId(), review.clientId());
        if (earlier.isPresent()) {
            return earlier.get();
        }
        recorded.add(review);
        return review.outcome();
    }
}
