package za.co.screenwise.app.decision;

import java.time.LocalDate;
import java.util.List;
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
            insert into decision_signal (decision_id, client_id, source, category, target_group, severity, score, evidence)
            values (:decisionId, :clientId, :source, :category, :targetGroup, :severity, :score,
                    jsonb_build_object('ref', cast(:evidenceRef as text)))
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
}
