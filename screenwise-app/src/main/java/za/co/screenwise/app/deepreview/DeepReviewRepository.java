package za.co.screenwise.app.deepreview;

import java.util.Optional;
import java.util.UUID;

/** Stores deep reviews and the human-queue items they create. Implementations are thread-safe. */
interface DeepReviewRepository {

    /** The first stored outcome for this decision, if it belongs to {@code clientId}. */
    Optional<DeepReviewOutcome> find(UUID decisionId, String clientId);

    /**
     * Stores the review, and an OPEN {@code review_queue_item} if it escalated, in one transaction.
     * If the client already has a review of this decision (a concurrent call stored first), stores
     * nothing and queues nothing: a decision is reviewed and queued at most once.
     *
     * @return the outcome now stored for the decision: this review's, or the one stored first
     */
    DeepReviewOutcome record(DeepReviewRecord review);
}
