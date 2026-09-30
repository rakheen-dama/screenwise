package za.co.screenwise.app.decision;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

/** The SQL itself is proven against Postgres by the prof-test stack (ADR 0007); this proves what it is given. */
class JdbcRetentionStoreTest {

    private static final Instant CUTOFF = Instant.parse("2025-09-26T02:30:00Z");

    private final JdbcClient jdbc = mock(JdbcClient.class);
    private final JdbcClient.StatementSpec statement = mock(JdbcClient.StatementSpec.class);
    private final JdbcClient.MappedQuerySpec<JdbcRetentionStore.Expired> query = mockQuery();
    private final NamedParameterJdbcTemplate batch = mock(NamedParameterJdbcTemplate.class);
    private final TransactionTemplate transaction = mock(TransactionTemplate.class);
    private final JdbcRetentionStore store = new JdbcRetentionStore(jdbc, batch, transaction);

    @SuppressWarnings("unchecked") // Mockito cannot mock a parameterised type without an unchecked cast.
    private static <T> JdbcClient.MappedQuerySpec<T> mockQuery() {
        return mock(JdbcClient.MappedQuerySpec.class);
    }

    JdbcRetentionStoreTest() {
        when(jdbc.sql(anyString())).thenReturn(statement);
        when(statement.param(anyString(), any())).thenReturn(statement);
        when(statement.query(ArgumentMatchers.<RowMapper<JdbcRetentionStore.Expired>>any()))
                .thenReturn(query);
        doAnswer(call -> {
                    TransactionCallback<?> work = call.getArgument(0);
                    return work.doInTransaction(mock(TransactionStatus.class));
                })
                .when(transaction)
                .execute(any());
    }

    @Test
    void locksTheOldestUnhashedRowsBeforeTheCutoffAcrossClients() {
        when(query.list()).thenReturn(List.of());

        assertThat(store.hashOriginalText(CUTOFF, 50, text -> "#")).isZero();

        verify(jdbc).sql(contains("original_text_hashed_at is null"));
        verify(jdbc).sql(contains("for update skip locked"));
        verify(statement).param("cutoff", OffsetDateTime.ofInstant(CUTOFF, ZoneOffset.UTC));
        verify(statement).param("limit", 50);
        verify(statement, never()).param(eq("clientId"), any());
        verify(batch, never()).batchUpdate(anyString(), any(SqlParameterSource[].class));
    }

    @Test
    void replacesEachTextWithItsHashAndMarksTheRow() {
        UUID id = UUID.randomUUID();
        OffsetDateTime createdAt = OffsetDateTime.parse("2025-01-02T03:04:05Z");
        when(query.list()).thenReturn(List.of(new JdbcRetentionStore.Expired(id, createdAt, "Riverbank Runners Club")));
        ArgumentCaptor<SqlParameterSource[]> rows = ArgumentCaptor.forClass(SqlParameterSource[].class);
        when(batch.batchUpdate(anyString(), rows.capture())).thenReturn(new int[] {1});

        assertThat(store.hashOriginalText(CUTOFF, 50, text -> "hash-of-" + text.length()))
                .isEqualTo(1);

        verify(batch).batchUpdate(contains("original_text_hashed_at = now()"), any(SqlParameterSource[].class));
        // The client's reference goes with the text (ADR 0011, owner 2026-09-27).
        verify(batch).batchUpdate(contains("client_ref = null"), any(SqlParameterSource[].class));
        SqlParameterSource row = rows.getValue()[0];
        assertThat(row.getValue("id")).isEqualTo(id);
        assertThat(row.getValue("createdAt")).isEqualTo(createdAt);
        assertThat(row.getValue("hash")).isEqualTo("hash-of-22");
    }

    @Test
    void anUpdateThatMissesARowFailsTheBatchInsteadOfLettingTheJobSpin() {
        when(query.list())
                .thenReturn(List.of(new JdbcRetentionStore.Expired(
                        UUID.randomUUID(), OffsetDateTime.parse("2025-01-02T03:04:05Z"), "Riverbank Runners Club")));
        when(batch.batchUpdate(anyString(), any(SqlParameterSource[].class))).thenReturn(new int[] {0});

        assertThatIllegalStateException()
                .isThrownBy(() -> store.hashOriginalText(CUTOFF, 50, text -> "#"))
                .withMessageNotContaining("Riverbank");
    }

    @Test
    void clearsAppealReasonsQueuedBeforeTheCutoffAcrossClientsKeepingTheItems() {
        when(statement.update()).thenReturn(2);

        assertThat(store.clearAppealReasons(CUTOFF)).isEqualTo(2);

        verify(jdbc).sql(contains("update review_queue_item set appeal_reason = null"));
        verify(jdbc).sql(contains("where created_at < :cutoff and appeal_reason is not null"));
        verify(statement).param("cutoff", OffsetDateTime.ofInstant(CUTOFF, ZoneOffset.UTC));
        verify(statement, never()).param(eq("clientId"), any());
    }

    @Test
    void theRowNeverPrintsItsText() {
        assertThat(new JdbcRetentionStore.Expired(UUID.randomUUID(), OffsetDateTime.now(ZoneOffset.UTC), "Riverbank")
                        .toString())
                .doesNotContain("Riverbank");
    }
}
