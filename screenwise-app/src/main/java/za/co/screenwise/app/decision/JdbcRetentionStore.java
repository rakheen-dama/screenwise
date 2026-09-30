package za.co.screenwise.app.decision;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.UnaryOperator;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Explicit SQL for retention. Spans every client on purpose: retention is an operator rule, not a
 * tenant query, and no row leaves the application. {@code skip locked} lets several instances run
 * the job at once without waiting on or repeating each other's rows.
 */
@Component
class JdbcRetentionStore implements RetentionStore {

    // Served by the partial index decision_text_unhashed; partitions after the cutoff are pruned.
    private static final String EXPIRED = """
            select id, created_at, original_text
            from decision
            where created_at < :cutoff and original_text_hashed_at is null
            order by created_at
            limit :limit
            for update skip locked
            """;

    // The client's reference goes with the text: clients may put identifiers in it (ADR 0011, owner
    // 2026-09-27). A replay after this is a new decision, which is harmless so long after.
    private static final String HASH = """
            update decision set original_text = :hash, original_text_hashed_at = now(), client_ref = null
            where id = :id and created_at = :createdAt
            """;

    // Served by the partial index review_queue_item_appeal_reason_created. Concurrent runs are safe: the
    // second waits on the first's row locks, then finds the reasons already cleared.
    private static final String CLEAR_APPEAL_REASONS = """
            update review_queue_item set appeal_reason = null
            where created_at < :cutoff and appeal_reason is not null
            """;

    private final JdbcClient jdbc;
    private final NamedParameterJdbcTemplate batch;
    private final TransactionTemplate transaction;

    JdbcRetentionStore(JdbcClient jdbc, NamedParameterJdbcTemplate batch, TransactionTemplate transaction) {
        this.jdbc = jdbc;
        this.batch = batch;
        this.transaction = transaction;
    }

    @Override
    public int hashOriginalText(Instant cutoff, int limit, UnaryOperator<String> hash) {
        Integer hashed = transaction.execute(status -> {
            List<Expired> expired = jdbc.sql(EXPIRED)
                    .param("cutoff", OffsetDateTime.ofInstant(cutoff, ZoneOffset.UTC))
                    .param("limit", limit)
                    .query((row, rowNumber) -> new Expired(
                            row.getObject("id", UUID.class),
                            row.getObject("created_at", OffsetDateTime.class),
                            row.getString("original_text")))
                    .list();
            if (expired.isEmpty()) {
                return 0;
            }
            SqlParameterSource[] rows = expired.stream()
                    .map(row -> new MapSqlParameterSource()
                            .addValue("id", row.id())
                            .addValue("createdAt", row.createdAt())
                            .addValue("hash", hash.apply(row.originalText())))
                    .toArray(SqlParameterSource[]::new);
            int updated = Arrays.stream(batch.batchUpdate(HASH, rows)).sum();
            if (updated != expired.size()) {
                // Rolls the batch back. Were it to commit, the same rows would come back next time and
                // the job would loop without end; this way the failure is counted.
                throw new IllegalStateException(
                        "Retention updated " + updated + " of " + expired.size() + " locked decisions");
            }
            return updated;
        });
        return Objects.requireNonNull(hashed, "hashed");
    }

    @Override
    public int clearAppealReasons(Instant cutoff) {
        return jdbc.sql(CLEAR_APPEAL_REASONS)
                .param("cutoff", OffsetDateTime.ofInstant(cutoff, ZoneOffset.UTC))
                .update();
    }

    /** One expired decision; prints no text. */
    record Expired(UUID id, OffsetDateTime createdAt, String originalText) {
        @Override
        public String toString() {
            return "Expired[id=" + id + "]";
        }
    }
}
