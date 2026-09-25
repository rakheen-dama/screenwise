package za.co.screenwise.app.deepreview;

import java.util.UUID;

/**
 * One deep review as it is stored.
 *
 * @param id the review's id
 * @param decisionId the decision reviewed
 * @param clientId the tenant, from the caller's credentials
 * @param provider the provider's name, or {@code none}
 * @param model the provider's model id, or {@code none}
 * @param outcome what it concluded
 * @param latencyMillis how long the provider took
 */
record DeepReviewRecord(
        UUID id,
        UUID decisionId,
        String clientId,
        String provider,
        String model,
        DeepReviewOutcome outcome,
        int latencyMillis) {}
