package za.co.screenwise.app.decision;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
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

    private static final String DECISION_COLUMNS = """
            insert into decision (id, client_id, text_type, policy_profile, original_text, normalised_text,
                                  verdict, confidence, reason_codes, lexicon_version, model_version,
                                  policy_version, created_at, client_ref)
            """;

    private static final String DECISION_VALUES = """
            :id, :clientId, :textType, :policyProfile, :originalText, :normalisedText,
            :verdict, :confidence, :reasonCodes, :lexiconVersion, :modelVersion,
            :policyVersion, :createdAt, :clientRef""";

    private static final String INSERT_DECISION = DECISION_COLUMNS + "values (" + DECISION_VALUES + ")";

    // A decision with a client reference has a derived id, and a replay derives the same one (ADR 0011):
    // the first decision stored under an id wins. The advisory lock makes the check and the insert one
    // step across instances; it is released at commit.
    private static final String LOCK_ID = "select pg_advisory_xact_lock(:key)";

    private static final String INSERT_DECISION_IF_ABSENT = DECISION_COLUMNS + "select " + DECISION_VALUES
            + "\nwhere not exists (select 1 from decision where id = :id)";

    private static final String INSERT_SIGNAL = """
            insert into decision_signal (decision_id, decision_created_at, client_id, source, category, target_group,
                                         severity, score, evidence)
            values (:decisionId, :decisionCreatedAt, :clientId, :source, :category, :targetGroup, :severity, :score,
                    jsonb_strip_nulls(jsonb_build_object('ref', cast(:evidenceRef as text),
                                                         'start', cast(:evidenceStart as integer),
                                                         'end', cast(:evidenceEnd as integer),
                                                         'distance', cast(:evidenceDistance as integer))))
            """;

    // array_to_string: the row maps onto a record, and a String is simpler to carry than a JDBC Array.
    private static final String FIND_DECISION = """
            select id, client_id, original_text, verdict, confidence,
                   array_to_string(reason_codes, ',') as reason_codes,
                   lexicon_version, model_version, policy_version, created_at,
                   original_text_hashed_at is not null as text_hashed
            from decision
            where id = :id and client_id = :clientId
            """;

    private static final String FIND_SIGNALS = """
            select source, category, target_group, severity, score, evidence ->> 'ref' as evidence_ref,
                   cast(evidence ->> 'start' as integer) as evidence_start,
                   cast(evidence ->> 'end' as integer) as evidence_end,
                   cast(evidence ->> 'distance' as integer) as evidence_distance
            from decision_signal
            where decision_id = :id and client_id = :clientId
            """;

    // At most one row: deep_review_client_decision is unique.
    private static final String FIND_DEEP_REVIEW = """
            select verdict, output ->> 'rationale' as rationale, created_at
            from deep_review
            where decision_id = :id and client_id = :clientId
            """;

    // The latest verdict stands: an appeal can bring a decision back to a reviewer.
    private static final String FIND_HUMAN_REVIEW = """
            select verdict, null as rationale, created_at
            from human_review
            where decision_id = :id and client_id = :clientId
            order by created_at desc, id desc
            limit 1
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

    /**
     * Inserts the decisions and their signals in one transaction. A decision with a client reference
     * is skipped, with its signals, when a decision with its id is already stored.
     */
    @Override
    public void insert(List<DecisionRecord> decisions) {
        List<DecisionRecord> plain = new ArrayList<>();
        List<DecisionRecord> referenced = new ArrayList<>();
        for (DecisionRecord decision : decisions) {
            (decision.clientRef().isPresent() ? referenced : plain).add(decision);
        }
        // One lock order for every instance, so two batches sharing ids cannot deadlock.
        referenced.sort(Comparator.comparing(DecisionRecord::id));
        transaction.executeWithoutResult(status -> {
            List<DecisionRecord> inserted = new ArrayList<>(plain);
            if (!plain.isEmpty()) {
                batch.batchUpdate(INSERT_DECISION, rows(plain));
            }
            for (DecisionRecord decision : referenced) {
                jdbc.sql(LOCK_ID).param("key", lockKey(decision.id())).query().singleRow();
            }
            if (!referenced.isEmpty()) {
                int[] counts = batch.batchUpdate(INSERT_DECISION_IF_ABSENT, rows(referenced));
                for (int i = 0; i < counts.length; i++) {
                    // pgjdbc reports the real count for each INSERT ... SELECT (it rewrites only
                    // VALUES batches, and reWriteBatchedInserts is off), so 0 means skipped. Were a
                    // driver to answer SUCCESS_NO_INFO (-2), the signals of a skipped decision would
                    // fail their foreign key, and the writer's one-by-one retry would skip it cleanly.
                    if (counts[i] != 0) {
                        inserted.add(referenced.get(i));
                    }
                }
            }
            SqlParameterSource[] signals = inserted.stream()
                    .flatMap(decision -> DecisionRows.signals(decision).stream())
                    .map(MapSqlParameterSource::new)
                    .toArray(SqlParameterSource[]::new);
            if (signals.length > 0) {
                batch.batchUpdate(INSERT_SIGNAL, signals);
            }
        });
    }

    private static SqlParameterSource[] rows(List<DecisionRecord> decisions) {
        return decisions.stream()
                .map(decision -> new MapSqlParameterSource(DecisionRows.decision(decision)))
                .toArray(SqlParameterSource[]::new);
    }

    /** The advisory lock key for an id; two ids sharing a key only wait for each other. */
    static long lockKey(UUID id) {
        return id.getMostSignificantBits() ^ id.getLeastSignificantBits();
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

    @Override
    public LaterStages laterStages(UUID id, String clientId) {
        return new LaterStages(
                stage(FIND_DEEP_REVIEW, id, clientId).map(row -> DecisionRows.stage(id, "deep_review", row)),
                stage(FIND_HUMAN_REVIEW, id, clientId).map(row -> DecisionRows.stage(id, "human_review", row)));
    }

    private Optional<DecisionRows.StageRow> stage(String sql, UUID id, String clientId) {
        return jdbc.sql(sql)
                .param("id", id)
                .param("clientId", clientId)
                .query(DecisionRows.StageRow.class)
                .optional();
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
                row.getObject("evidence_end", Integer.class),
                row.getObject("evidence_distance", Integer.class));
    }
}
