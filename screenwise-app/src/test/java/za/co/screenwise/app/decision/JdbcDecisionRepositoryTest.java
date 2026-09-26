package za.co.screenwise.app.decision;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;

/** The SQL itself is proven against Postgres by the prof-test stack (ADR 0007); this proves the tenant scoping. */
class JdbcDecisionRepositoryTest {

    private final JdbcClient jdbc = mock(JdbcClient.class);
    private final JdbcClient.StatementSpec statement = mock(JdbcClient.StatementSpec.class);
    private final JdbcClient.MappedQuerySpec<DecisionRows.DecisionRow> decisionQuery = mockQuery();
    private final JdbcClient.MappedQuerySpec<DecisionRows.SignalRow> signalQuery = mockQuery();
    private final JdbcDecisionRepository repository =
            new JdbcDecisionRepository(jdbc, mock(NamedParameterJdbcTemplate.class), mock(TransactionTemplate.class));

    private final UUID id = UUID.randomUUID();

    @SuppressWarnings("unchecked") // Mockito cannot mock a parameterised type without an unchecked cast.
    private static <T> JdbcClient.MappedQuerySpec<T> mockQuery() {
        return mock(JdbcClient.MappedQuerySpec.class);
    }

    JdbcDecisionRepositoryTest() {
        when(jdbc.sql(anyString())).thenReturn(statement);
        when(statement.param(anyString(), any())).thenReturn(statement);
        when(statement.query(DecisionRows.DecisionRow.class)).thenReturn(decisionQuery);
        when(statement.query(ArgumentMatchers.<RowMapper<DecisionRows.SignalRow>>any()))
                .thenReturn(signalQuery);
    }

    @Test
    void findFiltersTheDecisionAndItsSignalsByClient() {
        when(decisionQuery.optional())
                .thenReturn(Optional.of(new DecisionRows.DecisionRow(
                        id, "client-a", "qwxv", "REVIEW", 0.0, "UNCERTAIN", 3, "none", 1, false)));
        when(signalQuery.list()).thenReturn(List.of());

        Optional<StoredDecision> found = repository.find(id, "client-a");

        assertThat(found).map(StoredDecision::clientId).contains("client-a");
        verify(jdbc).sql(contains("from decision\n"));
        verify(jdbc).sql(contains("original_text_hashed_at is not null as text_hashed"));
        verify(jdbc).sql(contains("from decision_signal"));
        verify(statement, Mockito.times(2)).param("clientId", "client-a");
        verify(statement, Mockito.times(2)).param("id", id);
    }

    @Test
    void anUnknownDecisionSkipsTheSignalQuery() {
        when(decisionQuery.optional()).thenReturn(Optional.empty());

        assertThat(repository.find(id, "client-b")).isEmpty();
        verify(statement).param("clientId", "client-b");
        verify(signalQuery, never()).list();
    }
}
