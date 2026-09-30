package za.co.screenwise.app.deepreview;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

/** The SQL itself is proven against Postgres by the prof-test stack (ADR 0007); this proves tenant scoping. */
class JdbcDeepReviewRepositoryTest {

    private final JdbcClient jdbc = mock(JdbcClient.class);
    private final JdbcClient.StatementSpec statement = mock(JdbcClient.StatementSpec.class);
    private final TransactionTemplate transaction = mock(TransactionTemplate.class);
    private final JdbcDeepReviewRepository repository = new JdbcDeepReviewRepository(jdbc, transaction);
    private final UUID decisionId = UUID.randomUUID();

    JdbcDeepReviewRepositoryTest() {
        when(jdbc.sql(anyString())).thenReturn(statement);
        when(statement.param(anyString(), any())).thenReturn(statement);
        when(statement.update()).thenReturn(1);
        doAnswer(call -> {
                    TransactionCallback<?> work = call.getArgument(0);
                    return work.doInTransaction(mock(TransactionStatus.class));
                })
                .when(transaction)
                .execute(any());
    }

    private DeepReviewRecord review(DeepReviewOutcome.Verdict verdict) {
        return new DeepReviewRecord(
                UUID.randomUUID(), decisionId, "client-a", "fake", "fake-1", new DeepReviewOutcome(verdict, "why"), 3);
    }

    @Test
    void anEscalatedReviewIsStoredAndQueuedForTheSameClient() {
        repository.record(review(DeepReviewOutcome.Verdict.ESCALATED));

        verify(jdbc).sql(contains("insert into deep_review"));
        verify(jdbc).sql(contains("insert into review_queue_item"));
        // An open appeal of the decision is already the item a reviewer decides (T-035).
        verify(jdbc).sql(contains("on conflict (client_id, decision_id) where status = 'OPEN' do nothing"));
        verify(statement, times(2)).param("clientId", "client-a");
        verify(statement, times(2)).param("decisionId", decisionId);
        verify(statement).param("reason", JdbcDeepReviewRepository.QUEUE_REASON);
        verify(statement).param("status", JdbcDeepReviewRepository.QUEUE_STATUS);
        verify(statement, times(2)).update();
    }

    @Test
    void aConfidentReviewIsStoredButNotQueued() {
        DeepReviewRecord review = review(DeepReviewOutcome.Verdict.ALLOW);

        assertThat(repository.record(review)).isEqualTo(review.outcome());
        verify(jdbc, never()).sql(contains("review_queue_item"));
        verify(statement).param("verdict", "ALLOW");
    }

    @Test
    void whenTheClientAlreadyHasAReviewOfTheDecisionTheStoredOneIsReturnedAndNothingIsQueued() {
        DeepReviewOutcome stored = new DeepReviewOutcome(DeepReviewOutcome.Verdict.BLOCK, "stored first");
        when(statement.update()).thenReturn(0);
        JdbcClient.MappedQuerySpec<DeepReviewOutcome> query = mockQuery();
        when(statement.query(ArgumentMatchers.<RowMapper<DeepReviewOutcome>>any()))
                .thenReturn(query);
        when(query.optional()).thenReturn(Optional.of(stored));

        assertThat(repository.record(review(DeepReviewOutcome.Verdict.ESCALATED)))
                .isEqualTo(stored);
        verify(jdbc).sql(contains("on conflict (client_id, decision_id) do nothing"));
        verify(jdbc, never()).sql(contains("review_queue_item"));
        verify(statement, times(2)).param("clientId", "client-a");
    }

    @Test
    void findIsScopedToTheClient() {
        JdbcClient.MappedQuerySpec<DeepReviewOutcome> query = mockQuery();
        when(statement.query(ArgumentMatchers.<RowMapper<DeepReviewOutcome>>any()))
                .thenReturn(query);
        when(query.optional()).thenReturn(Optional.empty());

        assertThat(repository.find(decisionId, "client-b")).isEmpty();
        verify(statement).param("clientId", "client-b");
        verify(statement).param("decisionId", decisionId);
    }

    @SuppressWarnings("unchecked") // Mockito cannot mock a parameterised type without an unchecked cast.
    private static <T> JdbcClient.MappedQuerySpec<T> mockQuery() {
        return mock(JdbcClient.MappedQuerySpec.class);
    }
}
