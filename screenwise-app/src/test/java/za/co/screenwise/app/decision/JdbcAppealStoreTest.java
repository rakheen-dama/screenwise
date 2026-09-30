package za.co.screenwise.app.decision;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * The SQL itself, and the unique index it relies on, are proven against Postgres by the prof-test
 * stack (ADR 0007); this proves the client scoping and the conflict path.
 */
class JdbcAppealStoreTest {

    private final JdbcClient jdbc = mock(JdbcClient.class);
    private final JdbcClient.StatementSpec statement = mock(JdbcClient.StatementSpec.class);
    private final JdbcClient.MappedQuerySpec<UUID> openQuery = mockQuery();
    private final JdbcAppealStore store = new JdbcAppealStore(jdbc);

    private final UUID decisionId = UUID.randomUUID();

    @SuppressWarnings("unchecked") // Mockito cannot mock a parameterised type without an unchecked cast.
    private static <T> JdbcClient.MappedQuerySpec<T> mockQuery() {
        return mock(JdbcClient.MappedQuerySpec.class);
    }

    JdbcAppealStoreTest() {
        when(jdbc.sql(anyString())).thenReturn(statement);
        when(statement.param(anyString(), any())).thenReturn(statement);
        when(statement.query(UUID.class)).thenReturn(openQuery);
    }

    @Test
    void aNewAppealIsInsertedForTheClientAsAnOpenAppealWithItsReason() {
        when(statement.update()).thenReturn(1);

        UUID id = store.open(decisionId, "client-a", "Named after the river.");

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).sql(sql.capture());
        assertThat(sql.getValue())
                .contains("'APPEAL', 'OPEN', :appealReason")
                .contains("on conflict (client_id, decision_id) where status = 'OPEN' do nothing");
        verify(statement).param("id", id);
        verify(statement).param("clientId", "client-a");
        verify(statement).param("decisionId", decisionId);
        verify(statement).param("appealReason", "Named after the river.");
        verify(openQuery, never()).optional();
    }

    @Test
    void anItemAlreadyOpenWhateverItsReasonAnswersWithItsIdReadForTheSameClient() {
        UUID open = UUID.randomUUID();
        when(statement.update()).thenReturn(0);
        when(openQuery.optional()).thenReturn(Optional.of(open));

        assertThat(store.open(decisionId, "client-b", null)).isEqualTo(open);
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc, times(2)).sql(sql.capture());
        assertThat(sql.getAllValues().get(1))
                .contains("select id from review_queue_item")
                .contains("status = 'OPEN'")
                .doesNotContain("reason");
        verify(statement, times(2)).param("clientId", "client-b");
        verify(statement, times(2)).param("decisionId", decisionId);
    }

    @Test
    void anOpenAppealResolvedBetweenTheInsertAndTheReadIsInsertedAgain() {
        when(statement.update()).thenReturn(0, 1);
        when(openQuery.optional()).thenReturn(Optional.empty());

        UUID id = store.open(decisionId, "client-a", null);

        verify(statement).param("id", id);
        verify(statement, times(2)).update();
    }

    @Test
    void neverFindingNorInsertingFailsNamingOnlyTheDecision() {
        when(statement.update()).thenReturn(0);
        when(openQuery.optional()).thenReturn(Optional.empty());

        assertThatIllegalStateException()
                .isThrownBy(() -> store.open(decisionId, "client-a", "zzbadword"))
                .withMessage("No open appeal after 3 attempts for decision " + decisionId);
        verify(statement, times(3)).param(eq("appealReason"), eq("zzbadword"));
    }
}
