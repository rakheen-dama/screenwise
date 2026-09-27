package za.co.screenwise.app.lexicon;

import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import za.co.screenwise.app.lexicon.SnapshotRows.LexiconRow;
import za.co.screenwise.app.lexicon.SnapshotRows.PolicyProfileRow;
import za.co.screenwise.app.lexicon.SnapshotRows.RestrictedNameRow;
import za.co.screenwise.app.lexicon.SnapshotRows.VocabularyRow;
import za.co.screenwise.core.data.LexiconEntry;
import za.co.screenwise.core.data.RestrictedName;
import za.co.screenwise.core.policy.PolicyProfile;

/**
 * Reads snapshot data with explicit SQL. Only ACTIVE rows: the engine ignores the rest. Policy
 * profiles are read in the same transaction as the lexicon, so a snapshot never pairs one version's
 * lexicon with another moment's profiles.
 */
@Component
class JdbcSnapshotSource implements SnapshotSource {

    private static final String LEXICON = """
            select e.id, e.term, e.variants, e.languages, e.category, e.target_group, e.severity,
                   e.match_mode, e.fuzzy_tolerance, e.status, e.provenance, e.notes,
                   array(select x.phrase from lexicon_exception x where x.entry_id = e.id order by x.phrase)
                       as allow_phrases
            from lexicon_entry e
            where e.status = 'ACTIVE'
            order by e.id
            """;

    private static final String RESTRICTED_NAMES = """
            select id, name, aliases, list_type, match_rule, qualifiers, exceptions, legal_basis, owner,
                   review_date, status
            from restricted_name
            where status = 'ACTIVE'
            order by id
            """;

    private static final String VOCABULARY = """
            select token, kind, languages, source, licence
            from benign_vocab
            order by source, kind, token
            """;

    private static final String POLICY_PROFILES = """
            select name, version, rules::text as rules
            from policy_profile
            where status = 'ACTIVE'
            order by name
            """;

    private static final String POLICY_VERSIONS = """
            select name, version
            from policy_profile
            where status = 'ACTIVE'
            """;

    private final JdbcClient jdbc;
    private final TransactionTemplate snapshotRead;

    JdbcSnapshotSource(JdbcClient jdbc, PlatformTransactionManager transactions) {
        this.jdbc = jdbc;
        // One consistent view: the version and every row come from the same point in time.
        this.snapshotRead = new TransactionTemplate(transactions);
        snapshotRead.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        snapshotRead.setReadOnly(true);
    }

    @Override
    public SnapshotVersion currentVersion() {
        // Two autocommit reads, not one snapshot: a change landing between them makes this check see a
        // mix, which at worst triggers a load that reads both consistently, or leaves it to the next check.
        Map<String, Long> policies = new HashMap<>();
        jdbc.sql(POLICY_VERSIONS).query(rs -> {
            policies.put(rs.getString("name"), rs.getLong("version"));
        });
        return new SnapshotVersion(lexiconVersion(), policies);
    }

    private long lexiconVersion() {
        return jdbc.sql("select max(version) from lexicon_version")
                .query(Long.class)
                .single();
    }

    @Override
    public SnapshotData load() {
        SnapshotData data = snapshotRead.execute(status -> new SnapshotData(
                lexiconVersion(),
                jdbc.sql(LEXICON).query(JdbcSnapshotSource::lexiconEntry).list(),
                jdbc.sql(RESTRICTED_NAMES)
                        .query(JdbcSnapshotSource::restrictedName)
                        .list(),
                SnapshotRows.vocabularies(jdbc.sql(VOCABULARY)
                        .query(JdbcSnapshotSource::vocabulary)
                        .list()),
                jdbc.sql(POLICY_PROFILES)
                        .query(JdbcSnapshotSource::policyProfile)
                        .list()));
        if (data == null) {
            throw new IllegalStateException("snapshot read returned nothing");
        }
        return data;
    }

    private static LexiconEntry lexiconEntry(ResultSet rs, int row) throws SQLException {
        return SnapshotRows.lexiconEntry(new LexiconRow(
                rs.getString("id"),
                rs.getString("term"),
                strings(rs.getArray("variants")),
                strings(rs.getArray("languages")),
                rs.getString("category"),
                rs.getString("target_group"),
                rs.getString("severity"),
                rs.getString("match_mode"),
                rs.getInt("fuzzy_tolerance"),
                strings(rs.getArray("allow_phrases")),
                rs.getString("status"),
                rs.getString("provenance"),
                rs.getString("notes")));
    }

    private static RestrictedName restrictedName(ResultSet rs, int row) throws SQLException {
        return SnapshotRows.restrictedName(new RestrictedNameRow(
                rs.getString("id"),
                rs.getString("name"),
                strings(rs.getArray("aliases")),
                rs.getString("list_type"),
                rs.getString("match_rule"),
                strings(rs.getArray("qualifiers")),
                strings(rs.getArray("exceptions")),
                rs.getString("legal_basis"),
                rs.getString("owner"),
                rs.getObject("review_date", java.time.LocalDate.class),
                rs.getString("status")));
    }

    private static PolicyProfile policyProfile(ResultSet rs, int row) throws SQLException {
        return SnapshotRows.policyProfile(
                new PolicyProfileRow(rs.getString("name"), rs.getLong("version"), rs.getString("rules")));
    }

    private static VocabularyRow vocabulary(ResultSet rs, int row) throws SQLException {
        return new VocabularyRow(
                rs.getString("token"),
                rs.getString("kind"),
                strings(rs.getArray("languages")),
                rs.getString("source"),
                rs.getString("licence"));
    }

    private static List<String> strings(Array array) throws SQLException {
        try {
            return List.of((String[]) array.getArray());
        } finally {
            array.free();
        }
    }
}
