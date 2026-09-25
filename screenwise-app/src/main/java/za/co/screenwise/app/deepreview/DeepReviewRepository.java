package za.co.screenwise.app.deepreview;

import java.util.Optional;
import java.util.UUID;

/** Stores deep reviews and the human-queue items they create. Implementations are thread-safe. */
interface DeepReviewRepository {

    /** The first stored outcome for this decision, if it belongs to {@code clientId}. */
    Optional<DeepReviewOutcome> find(UUID decisionId, String clientId);

    /** Stores the review, and an OPEN {@code review_queue_item} if it escalated, in one transaction. */
    void record(DeepReviewRecord review);
}
