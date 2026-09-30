package za.co.screenwise.app.decision;

import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Explicit SQL for appeals on {@code review_queue_item}; every statement is scoped by client. */
@Component
class JdbcAppealStore implements AppealStore {

    // review_queue_item_open_appeal allows one OPEN appeal per client and decision; a concurrent insert
    // waits for the other transaction and, once it commits, does nothing. The predicate is literal
    // because ON CONFLICT infers a partial index only from a WHERE clause that implies the index's.
    private static final String INSERT = """
            insert into review_queue_item (id, decision_id, client_id, reason, status, appeal_reason)
            values (:id, :decisionId, :clientId, 'APPEAL', 'OPEN', :appealReason)
            on conflict (client_id, decision_id) where reason = 'APPEAL' and status = 'OPEN' do nothing
            """;

    private static final String OPEN = """
            select id from review_queue_item
            where client_id = :clientId and decision_id = :decisionId and reason = 'APPEAL' and status = 'OPEN'
            """;

    // Each round either inserts or finds the open item, unless a reviewer resolves that item in between;
    // two such races in a row would take a reviewer acting within milliseconds, twice.
    private static final int ATTEMPTS = 3;

    private final JdbcClient jdbc;

    JdbcAppealStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public UUID open(UUID decisionId, String clientId, @Nullable String reason) {
        for (int attempt = 0; attempt < ATTEMPTS; attempt++) {
            UUID id = UUID.randomUUID();
            int inserted = jdbc.sql(INSERT)
                    .param("id", id)
                    .param("decisionId", decisionId)
                    .param("clientId", clientId)
                    .param("appealReason", reason)
                    .update();
            if (inserted == 1) {
                return id;
            }
            Optional<UUID> open = jdbc.sql(OPEN)
                    .param("clientId", clientId)
                    .param("decisionId", decisionId)
                    .query(UUID.class)
                    .optional();
            if (open.isPresent()) {
                return open.get();
            }
        }
        throw new IllegalStateException("No open appeal after " + ATTEMPTS + " attempts for decision " + decisionId);
    }
}
