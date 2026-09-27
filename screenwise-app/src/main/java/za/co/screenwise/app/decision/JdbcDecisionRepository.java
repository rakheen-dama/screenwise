package za.co.screenwise.app.decision;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Explicit SQL for decisions. Batches go through {@link NamedParameterJdbcTemplate} because
 * {@link JdbcClient} has no batch API.
 */
@Component
class JdbcDecisionRepository implements DecisionRepository {

    private static final String INSERT_DECISION = """
            insert into decision (id, client_id, text_type, policy_profile, original_text, normalised_text,
                                  verdict, confidence, reason_codes, lexicon_version, model_version,
                                  policy_version, created_at)
            values (:id, :clientId, :textType, :policyProfile, :originalText, :normalisedText,
                    :verdict, :confidence, :reasonCodes, :lexiconVersion, :modelVersion,
                    :policyVersion, :createdAt)
            """;

    private static final String INSERT_SIGNAL = """
            insert into decision_signal (decision_id, decision_created_at, client_id, source, category, target_group,
                                         severity, score, evidence)
            values (:decisionId, :decisionCreatedAt, :clientId, :source, :category, :targetGroup, :severity, :score,
                    jsonb_strip_nulls(jsonb_build_object('ref', cast(:evidenceRef as text),
                                                         'start', cast(:evidenceStart as integer),
                                                         'end', cast(:evidenceEnd as integer))))
            """;

    // array_to_string: the row maps onto a record, and a String is simpler to carry than a JDBC Array.
    private static final String FIND_DECISION = """
            select id, client_id, original_text, verdict, confidence,
                   array_to_string(reason_codes, ',') as reason_codes,
                   lexicon_version, model_version, policy_version,
                   original_text_hashed_at is not null as text_hashed
            from decision
            where id = :id and client_id = :clientId
            """;

    private static final String FIND_SIGNALS = """
            select source, category, target_group, severity, score, evidence ->> 'ref' as evidence_ref,
                   cast(evidence ->> 'start' as integer) as evidence_start,
                   cast(evidence ->> 'end' as integer) as evidence_end
            from decision_signal
            where decision_id = :id and client_id = :clientId
            """;

    private final JdbcClient jdbc;
    private final NamedParameterJdbcTemplate batch;
    private final TransactionTemplate transaction;

    JdbcDecisionRepository(JdbcClient jdbc, NamedParameterJdbcTemplate batch, TransactionTemplate transaction) {
        this.jdbc = jdbc;
        this.batch = batch;
        this.transaction = transaction;
    }

    @Override
    public void ensurePartitions(LocalDate day) {
        jdbc.sql("select ensure_decision_partitions(:day)")
                .param("day", day)
                .query()
                .singleRow();
    }

    @Override
    public void insert(List<DecisionRecord> decisions) {
        SqlParameterSource[] rows = decisions.stream()
                .map(decision -> new MapSqlParameterSource(DecisionRows.decision(decision)))
                .toArray(SqlParameterSource[]::new);
        SqlParameterSource[] signals = decisions.stream()
                .flatMap(decision -> DecisionRows.signals(decision).stream())
                .map(MapSqlParameterSource::new)
                .toArray(SqlParameterSource[]::new);
        transaction.executeWithoutResult(status -> {
            batch.batchUpdate(INSERT_DECISION, rows);
            if (signals.length > 0) {
                batch.batchUpdate(INSERT_SIGNAL, signals);
            }
        });
    }

    @Override
    public Optional<StoredDecision> find(UUID id, String clientId) {
        Optional<DecisionRows.DecisionRow> decision = jdbc.sql(FIND_DECISION)
                .param("id", id)
                .param("clientId", clientId)
                .query(DecisionRows.DecisionRow.class)
                .optional();
        if (decision.isEmpty()) {
            return Optional.empty();
        }
        List<DecisionRows.SignalRow> signals = jdbc.sql(FIND_SIGNALS)
                .param("id", id)
                .param("clientId", clientId)
                .query(JdbcDecisionRepository::signalRow)
                .list();
        return Optional.of(DecisionRows.stored(decision.get(), signals));
    }

    private static DecisionRows.SignalRow signalRow(ResultSet row, int rowNumber) throws SQLException {
        return new DecisionRows.SignalRow(
                row.getString("source"),
                row.getString("category"),
                row.getString("target_group"),
                row.getString("severity"),
                row.getDouble("score"),
                row.getString("evidence_ref"),
                row.getObject("evidence_start", Integer.class),
                row.getObject("evidence_end", Integer.class));
    }
}
