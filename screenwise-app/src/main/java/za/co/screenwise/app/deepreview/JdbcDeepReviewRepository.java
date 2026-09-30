package za.co.screenwise.app.deepreview;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** Explicit SQL for {@code deep_review} and {@code review_queue_item}. */
@Component
class JdbcDeepReviewRepository implements DeepReviewRepository {

    static final String QUEUE_REASON = "DEEP_REVIEW_ESCALATED";
    static final String QUEUE_STATUS = "OPEN";

    // At most one row: deep_review_client_decision is unique.
    private static final String FIND = """
            select verdict, output ->> 'rationale' as rationale
            from deep_review
            where decision_id = :decisionId and client_id = :clientId
            """;

    private static final String INSERT_REVIEW = """
            insert into deep_review (id, decision_id, client_id, provider, model, output, verdict, latency_ms)
            values (:id, :decisionId, :clientId, :provider, :model,
                    jsonb_build_object('rationale', cast(:rationale as text)), :verdict, :latencyMs)
            on conflict (client_id, decision_id) do nothing
            """;

    // review_queue_item_one_open: if the client already appealed the decision, that open item is the
    // one a reviewer decides, so the escalation queues nothing more.
    private static final String INSERT_QUEUE_ITEM = """
            insert into review_queue_item (id, decision_id, client_id, reason, status)
            values (:id, :decisionId, :clientId, :reason, :status)
            on conflict (client_id, decision_id) where status = 'OPEN' do nothing
            """;

    private final JdbcClient jdbc;
    private final TransactionTemplate transaction;

    JdbcDeepReviewRepository(JdbcClient jdbc, TransactionTemplate transaction) {
        this.jdbc = jdbc;
        this.transaction = transaction;
    }

    @Override
    public Optional<DeepReviewOutcome> find(UUID decisionId, String clientId) {
        return jdbc.sql(FIND)
                .param("decisionId", decisionId)
                .param("clientId", clientId)
                .query((row, rowNumber) -> new DeepReviewOutcome(
                        DeepReviewOutcome.Verdict.valueOf(row.getString("verdict")), row.getString("rationale")))
                .optional();
    }

    @Override
    public DeepReviewOutcome record(DeepReviewRecord review) {
        DeepReviewOutcome stored = transaction.execute(status -> {
            int inserted = jdbc.sql(INSERT_REVIEW)
                    .param("id", review.id())
                    .param("decisionId", review.decisionId())
                    .param("clientId", review.clientId())
                    .param("provider", review.provider())
                    .param("model", review.model())
                    .param("rationale", review.outcome().rationale())
                    .param("verdict", review.outcome().verdict().name())
                    .param("latencyMs", review.latencyMillis())
                    .update();
            if (inserted == 0) {
                // The insert waited for the other transaction and saw its commit, so the row is visible.
                return find(review.decisionId(), review.clientId())
                        .orElseThrow(() -> new IllegalStateException("Conflicting deep review not found"));
            }
            if (review.outcome().verdict() == DeepReviewOutcome.Verdict.ESCALATED) {
                jdbc.sql(INSERT_QUEUE_ITEM)
                        .param("id", UUID.randomUUID())
                        .param("decisionId", review.decisionId())
                        .param("clientId", review.clientId())
                        .param("reason", QUEUE_REASON)
                        .param("status", QUEUE_STATUS)
                        .update();
            }
            return review.outcome();
        });
        return Objects.requireNonNull(stored, "stored");
    }
}
