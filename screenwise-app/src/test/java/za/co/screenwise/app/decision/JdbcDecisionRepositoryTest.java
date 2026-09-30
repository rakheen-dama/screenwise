package za.co.screenwise.app.decision;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.InOrder;
import org.mockito.Mockito;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The SQL itself is proven against Postgres by the prof-test stack (ADR 0007); this proves the tenant
 * scoping and the order of the idempotent insert.
 */
class JdbcDecisionRepositoryTest {

    private final JdbcClient jdbc = mock(JdbcClient.class);
    private final JdbcClient.StatementSpec statement = mock(JdbcClient.StatementSpec.class);
    private final JdbcClient.MappedQuerySpec<DecisionRows.DecisionRow> decisionQuery = mockQuery();
    private final JdbcClient.MappedQuerySpec<DecisionRows.SignalRow> signalQuery = mockQuery();
    private final JdbcClient.MappedQuerySpec<DecisionRows.StageRow> stageQuery = mockQuery();
    private final NamedParameterJdbcTemplate batch = mock(NamedParameterJdbcTemplate.class);
    private final JdbcDecisionRepository repository =
            new JdbcDecisionRepository(jdbc, batch, new TransactionTemplate(mock(PlatformTransactionManager.class)));

    private final UUID id = UUID.randomUUID();

    @SuppressWarnings("unchecked") // Mockito cannot mock a parameterised type without an unchecked cast.
    private static <T> JdbcClient.MappedQuerySpec<T> mockQuery() {
        return mock(JdbcClient.MappedQuerySpec.class);
    }

    JdbcDecisionRepositoryTest() {
        when(jdbc.sql(anyString())).thenReturn(statement);
        when(statement.param(anyString(), any())).thenReturn(statement);
        when(statement.query(DecisionRows.DecisionRow.class)).thenReturn(decisionQuery);
        when(statement.query(DecisionRows.StageRow.class)).thenReturn(stageQuery);
        when(statement.query(ArgumentMatchers.<RowMapper<DecisionRows.SignalRow>>any()))
                .thenReturn(signalQuery);
        when(statement.query()).thenReturn(mock(JdbcClient.ResultQuerySpec.class));
    }

    @Test
    void referencedDecisionsAreLockedInIdOrderAndOneAlreadyStoredSkipsItsSignals() {
        DecisionRecord plain = Decisions.blocked("client-a");
        DecisionRecord low = withRef(new UUID(1, 1));
        DecisionRecord high = withRef(new UUID(2, 2));
        when(batch.batchUpdate(contains("where not exists"), any(SqlParameterSource[].class)))
                .thenReturn(new int[] {1, 0});

        repository.insert(List.of(plain, high, low));

        InOrder locks = Mockito.inOrder(statement);
        locks.verify(statement).param("key", JdbcDecisionRepository.lockKey(low.id()));
        locks.verify(statement).param("key", JdbcDecisionRepository.lockKey(high.id()));
        ArgumentCaptor<SqlParameterSource[]> referenced = ArgumentCaptor.forClass(SqlParameterSource[].class);
        verify(batch).batchUpdate(contains("where not exists"), referenced.capture());
        assertThat(referenced.getValue()).extracting(row -> row.getValue("id")).containsExactly(low.id(), high.id());
        assertThat(referenced.getValue())
                .extracting(row -> row.getValue("clientRef"))
                .containsOnly("grp-1");
        ArgumentCaptor<SqlParameterSource[]> signals = ArgumentCaptor.forClass(SqlParameterSource[].class);
        verify(batch).batchUpdate(contains("insert into decision_signal"), signals.capture());
        assertThat(signals.getValue())
                .extracting(row -> row.getValue("decisionId"))
                .containsExactlyInAnyOrder(plain.id(), low.id());
    }

    @Test
    void decisionsWithoutAReferenceTakeNoLock() {
        DecisionRecord plain = Decisions.blocked("client-a");

        repository.insert(List.of(plain));

        verify(jdbc, never()).sql(contains("pg_advisory_xact_lock"));
        verify(batch, never()).batchUpdate(contains("where not exists"), any(SqlParameterSource[].class));
        verify(batch).batchUpdate(contains("values (:id,"), any(SqlParameterSource[].class));
    }

    private static DecisionRecord withRef(UUID id) {
        DecisionRecord decision = Decisions.blocked("client-a");
        return new DecisionRecord(
                id,
                decision.clientId(),
                decision.request(),
                decision.result(),
                decision.createdAt(),
                Optional.of("grp-1"));
    }

    @Test
    void findFiltersTheDecisionAndItsSignalsByClient() {
        when(decisionQuery.optional())
                .thenReturn(Optional.of(new DecisionRows.DecisionRow(
                        id,
                        "client-a",
                        "qwxv",
                        "REVIEW",
                        0.0,
                        "UNCERTAIN",
                        3,
                        "none",
                        1,
                        OffsetDateTime.ofInstant(Decisions.AT, ZoneOffset.UTC),
                        false)));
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
    void laterStagesReadsDeepAndHumanReviewForTheClientOnlyTakingTheLatestHumanVerdict() {
        OffsetDateTime at = OffsetDateTime.ofInstant(Decisions.AT, ZoneOffset.UTC);
        when(stageQuery.optional())
                .thenReturn(Optional.of(new DecisionRows.StageRow("ESCALATED", "Sent on.", at)))
                .thenReturn(Optional.of(new DecisionRows.StageRow("ALLOW", null, at.plusHours(1))));

        LaterStages later = repository.laterStages(id, "client-a");

        assertThat(later.deepReview()).contains(new StageVerdict(DecisionVerdict.ESCALATED, "Sent on.", Decisions.AT));
        assertThat(later.humanReview())
                .contains(new StageVerdict(DecisionVerdict.ALLOW, null, Decisions.AT.plusSeconds(3600)));
        verify(jdbc).sql(contains("from deep_review"));
        verify(jdbc).sql(contains("from human_review"));
        verify(jdbc).sql(contains("order by created_at desc, id desc\nlimit 1"));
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
