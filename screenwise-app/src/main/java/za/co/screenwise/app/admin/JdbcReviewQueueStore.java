package za.co.screenwise.app.admin;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import za.co.screenwise.app.platform.AuditLog;

/**
 * Explicit SQL for the review queue. Reads span clients by design (package docs); writes take the
 * client id from the claimed queue row.
 */
@Component
class JdbcReviewQueueStore implements ReviewQueueStore {

    // LEFT JOIN: the async writer may not have stored the decision yet; the row shows without text.
    private static final String OPEN = """
            select q.id, q.decision_id, q.client_id, q.reason, q.created_at, d.original_text, q.appeal_reason,
                   exists (select 1 from decision_signal s
                           where s.decision_id = q.decision_id and s.client_id = q.client_id
                             and s.severity = 'SEVERE') as severe
            from review_queue_item q
            left join decision d on d.id = q.decision_id and d.client_id = q.client_id
            where q.status = 'OPEN'
            order by q.created_at, q.id
            limit :limit
            """;

    // Claim first: of two reviewers acting at once, only one gets the row back.
    private static final String CLAIM = """
            update review_queue_item set status = 'DONE', assigned_to = :reviewer
            where id = :id and status = 'OPEN'
            returning decision_id, client_id
            """;

    private static final String NORMALISED_TEXT = """
            select normalised_text from decision where id = :decisionId and client_id = :clientId
            """;

    private static final String INSERT_REVIEW = """
            insert into human_review (id, decision_id, client_id, reviewer_id, verdict)
            values (:id, :decisionId, :clientId, :reviewer, :verdict)
            """;

    private static final String INSERT_EXEMPLAR = """
            insert into exemplar (id, client_id, normalised_text, final_verdict, source_review_id)
            values (:id, :clientId, :normalisedText, :verdict, :reviewId)
            """;

    private final JdbcClient jdbc;
    private final TransactionTemplate transaction;
    private final AuditLog audit;

    JdbcReviewQueueStore(JdbcClient jdbc, TransactionTemplate transaction, AuditLog audit) {
        this.jdbc = jdbc;
        this.transaction = transaction;
        this.audit = audit;
    }

    @Override
    public List<QueueRow> openAcrossClients(int limit) {
        return jdbc.sql(OPEN)
                .param("limit", limit)
                .query(JdbcReviewQueueStore::row)
                .list();
    }

    @Override
    public Resolution resolve(UUID itemId, ReviewVerdict verdict, String reviewer) {
        Resolution resolution = transaction.execute(status -> {
            Optional<Claimed> claimed = jdbc.sql(CLAIM)
                    .param("id", itemId)
                    .param("reviewer", reviewer)
                    .query((row, rowNumber) ->
                            new Claimed(row.getObject("decision_id", UUID.class), row.getString("client_id")))
                    .optional();
            if (claimed.isEmpty()) {
                return Resolution.NOT_OPEN;
            }
            Claimed item = claimed.get();
            Optional<String> normalisedText = jdbc.sql(NORMALISED_TEXT)
                    .param("decisionId", item.decisionId())
                    .param("clientId", item.clientId())
                    .query(String.class)
                    .optional();
            if (normalisedText.isEmpty()) {
                // Undo the claim: the item stays OPEN until its decision lands.
                status.setRollbackOnly();
                return Resolution.DECISION_NOT_STORED;
            }
            UUID reviewId = UUID.randomUUID();
            jdbc.sql(INSERT_REVIEW)
                    .param("id", reviewId)
                    .param("decisionId", item.decisionId())
                    .param("clientId", item.clientId())
                    .param("reviewer", reviewer)
                    .param("verdict", verdict.name())
                    .update();
            jdbc.sql(INSERT_EXEMPLAR)
                    .param("id", UUID.randomUUID())
                    .param("clientId", item.clientId())
                    .param("normalisedText", normalisedText.get())
                    .param("verdict", verdict.name())
                    .param("reviewId", reviewId)
                    .update();
            // Ids and the verdict only: the audit log never holds screened text.
            audit.record(
                    reviewer,
                    "queue.resolve",
                    "review_queue_item:" + itemId,
                    Map.of(
                            "decisionId", item.decisionId().toString(),
                            "humanReviewId", reviewId.toString(),
                            "verdict", verdict.name()));
            return Resolution.RESOLVED;
        });
        if (resolution == null) {
            throw new IllegalStateException("queue resolve returned nothing");
        }
        return resolution;
    }

    private static QueueRow row(ResultSet row, int rowNumber) throws SQLException {
        return new QueueRow(
                row.getObject("id", UUID.class),
                row.getObject("decision_id", UUID.class),
                row.getString("client_id"),
                row.getString("reason"),
                row.getTimestamp("created_at").toInstant(),
                row.getString("original_text"),
                row.getString("appeal_reason"),
                row.getBoolean("severe"));
    }

    private record Claimed(UUID decisionId, String clientId) {}
}
