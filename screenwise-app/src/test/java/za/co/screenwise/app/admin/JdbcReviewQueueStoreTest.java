package za.co.screenwise.app.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;
import za.co.screenwise.app.platform.AuditLog;

/** The SQL itself is proven against Postgres by the prof-test stack (ADR 0007). */
class JdbcReviewQueueStoreTest {

    private static final UUID ITEM = UUID.randomUUID();
    private static final UUID DECISION = UUID.randomUUID();

    private final JdbcClient jdbc = mock(JdbcClient.class);
    private final JdbcClient.StatementSpec statement = mock(JdbcClient.StatementSpec.class);
    private final JdbcClient.MappedQuerySpec<Object> claim = mockQuery();
    private final JdbcClient.MappedQuerySpec<String> text = mockQuery();
    private final TransactionTemplate transaction = mock(TransactionTemplate.class);
    private final TransactionStatus status = mock(TransactionStatus.class);
    private final AuditLog audit = mock(AuditLog.class);
    private final JdbcReviewQueueStore store = new JdbcReviewQueueStore(jdbc, transaction, audit);

    @SuppressWarnings("unchecked") // Mockito cannot mock a parameterised type without an unchecked cast.
    private static <T> JdbcClient.MappedQuerySpec<T> mockQuery() {
        return mock(JdbcClient.MappedQuerySpec.class);
    }

    JdbcReviewQueueStoreTest() throws Exception {
        when(jdbc.sql(anyString())).thenReturn(statement);
        when(statement.param(anyString(), any())).thenReturn(statement);
        when(statement.query(ArgumentMatchers.<RowMapper<Object>>any())).thenReturn(claim);
        when(statement.query(String.class)).thenReturn(text);
        when(transaction.execute(any())).thenAnswer(call -> {
            TransactionCallback<?> work = call.getArgument(0);
            return work.doInTransaction(status);
        });
    }

    private void claimed(String clientId) throws Exception {
        // The claim's row mapper builds a private record; run it on a mocked result set.
        when(claim.optional()).thenAnswer(call -> {
            ArgumentCaptor<RowMapper<Object>> mapper = ArgumentCaptor.captor();
            verify(statement).query(mapper.capture());
            java.sql.ResultSet row = mock(java.sql.ResultSet.class);
            when(row.getObject("decision_id", UUID.class)).thenReturn(DECISION);
            when(row.getString("client_id")).thenReturn(clientId);
            return Optional.ofNullable(mapper.getValue().mapRow(row, 0));
        });
    }

    @Test
    void resolvingClaimsTheItemThenWritesReviewExemplarAndAuditForTheRowsClient() throws Exception {
        claimed("client-b");
        when(text.optional()).thenReturn(Optional.of("qwxv plonk"));

        assertThat(store.resolve(ITEM, ReviewVerdict.ALLOW, "reviewer"))
                .isEqualTo(ReviewQueueStore.Resolution.RESOLVED);

        verify(jdbc).sql(contains("status = 'OPEN'\n" + "returning"));
        verify(jdbc).sql(contains("insert into human_review"));
        verify(jdbc).sql(contains("insert into exemplar"));
        // The client id comes from the claimed row: once for the text lookup, the review and the exemplar.
        verify(statement, times(3)).param("clientId", "client-b");
        verify(statement).param("normalisedText", "qwxv plonk");
        ArgumentCaptor<Map<String, Object>> after = ArgumentCaptor.captor();
        verify(audit).record(eq("reviewer"), eq("queue.resolve"), eq("review_queue_item:" + ITEM), after.capture());
        assertThat(after.getValue())
                .containsEntry("decisionId", DECISION.toString())
                .containsEntry("verdict", "ALLOW")
                .doesNotContainValue("qwxv plonk");
    }

    @Test
    void anItemAnotherReviewerTookIsNotOpenAndNothingIsWritten() {
        when(claim.optional()).thenReturn(Optional.empty());

        assertThat(store.resolve(ITEM, ReviewVerdict.BLOCK, "reviewer"))
                .isEqualTo(ReviewQueueStore.Resolution.NOT_OPEN);

        verify(jdbc, never()).sql(contains("insert into"));
        verify(audit, never()).record(anyString(), anyString(), anyString(), anyMap());
    }

    @Test
    void anUnstoredDecisionRollsTheClaimBack() throws Exception {
        claimed("client-a");
        when(text.optional()).thenReturn(Optional.empty());

        assertThat(store.resolve(ITEM, ReviewVerdict.BLOCK, "reviewer"))
                .isEqualTo(ReviewQueueStore.Resolution.DECISION_NOT_STORED);

        verify(status).setRollbackOnly();
        verify(jdbc, never()).sql(contains("insert into"));
    }
}
