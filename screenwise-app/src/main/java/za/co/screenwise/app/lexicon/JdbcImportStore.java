package za.co.screenwise.app.lexicon;

import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import za.co.screenwise.app.lexicon.ImportRows.LexiconRow;
import za.co.screenwise.app.lexicon.ImportRows.RestrictedRow;
import za.co.screenwise.app.lexicon.ImportRows.TokenKey;
import za.co.screenwise.app.lexicon.ImportRows.TokenRow;
import za.co.screenwise.app.platform.AuditLog;

/**
 * Explicit SQL for the importer. The version table is locked first, so two imports (or an import
 * and a console activation) take turns instead of racing for the same version number. Ids and
 * sources go in as arrays ({@code = any(...)}), so a large import is one statement, not thousands
 * of parameters.
 */
@Component
class JdbcImportStore implements ImportStore {

    private static final String LOCK = "lock table lexicon_version in exclusive mode";

    private static final String READ_LEXICON = """
            select e.id, e.term, e.variants, e.languages, e.category, e.target_group, e.severity, e.match_mode,
                   e.fuzzy_tolerance, e.status, e.provenance, e.notes,
                   array(select x.phrase from lexicon_exception x where x.entry_id = e.id) as allow_phrases
            from lexicon_entry e
            where e.id = any(:ids)
            """;

    private static final String READ_RESTRICTED = """
            select id, name, aliases, list_type, match_rule, qualifiers, exceptions, legal_basis, owner,
                   review_date, status
            from restricted_name
            where id = any(:ids)
            """;

    private static final String READ_TOKENS = """
            select token, kind, source, languages, licence from benign_vocab where source = any(:sources)
            """;

    // created_by is left alone: it names a console drafter, and imported rows have none.
    private static final String UPSERT_LEXICON = """
            insert into lexicon_entry (id, term, variants, languages, category, target_group, severity,
                                       match_mode, fuzzy_tolerance, status, provenance, notes, updated_at)
            values (:id, :term, :variants, :languages, :category, :targetGroup, :severity,
                    :matchMode, :fuzzyTolerance, :status, :provenance, :notes, now())
            on conflict (id) do update set
                term = excluded.term, variants = excluded.variants, languages = excluded.languages,
                category = excluded.category, target_group = excluded.target_group,
                severity = excluded.severity, match_mode = excluded.match_mode,
                fuzzy_tolerance = excluded.fuzzy_tolerance, status = excluded.status,
                provenance = excluded.provenance, notes = excluded.notes, updated_at = now()
            """;

    private static final String DELETE_PHRASES = "delete from lexicon_exception where entry_id = any(:ids)";

    private static final String INSERT_PHRASE =
            "insert into lexicon_exception (entry_id, phrase) values (:entryId, :phrase)";

    private static final String UPSERT_RESTRICTED = """
            insert into restricted_name (id, name, aliases, list_type, match_rule, qualifiers, exceptions,
                                         legal_basis, owner, review_date, status, updated_at)
            values (:id, :name, :aliases, :listType, :matchRule, :qualifiers, :exceptions,
                    :legalBasis, :owner, :reviewDate, :status, now())
            on conflict (id) do update set
                name = excluded.name, aliases = excluded.aliases, list_type = excluded.list_type,
                match_rule = excluded.match_rule, qualifiers = excluded.qualifiers,
                exceptions = excluded.exceptions, legal_basis = excluded.legal_basis,
                owner = excluded.owner, review_date = excluded.review_date, status = excluded.status,
                updated_at = now()
            """;

    private static final String UPSERT_TOKEN = """
            insert into benign_vocab (token, kind, languages, source, licence)
            values (:token, :kind, :languages, :source, :licence)
            on conflict (token, kind, source) do update set
                languages = excluded.languages, licence = excluded.licence
            """;

    private static final String INSERT_VERSION = """
            insert into lexicon_version (version, created_by, change_summary)
            select max(version) + 1, :creator, :summary from lexicon_version
            returning version
            """;

    static final String AUDIT_ACTION = "data.import";

    private final JdbcClient jdbc;
    private final NamedParameterJdbcTemplate batch;
    private final TransactionTemplate transaction;
    private final AuditLog audit;

    JdbcImportStore(
            JdbcClient jdbc, NamedParameterJdbcTemplate batch, TransactionTemplate transaction, AuditLog audit) {
        this.jdbc = jdbc;
        this.batch = batch;
        this.transaction = transaction;
        this.audit = audit;
    }

    @Override
    public <T> T locked(Function<Transaction, T> work) {
        T result = transaction.execute(status -> {
            jdbc.sql(LOCK).update();
            return work.apply(new Tx());
        });
        return Objects.requireNonNull(result, "result");
    }

    private final class Tx implements Transaction {

        @Override
        public Map<String, LexiconRow> lexicon(Collection<String> ids) {
            return byKey(
                    jdbc.sql(READ_LEXICON)
                            .param("ids", ids.toArray(String[]::new))
                            .query(JdbcImportStore::lexiconRow)
                            .list(),
                    LexiconRow::id);
        }

        @Override
        public Map<String, RestrictedRow> restrictedNames(Collection<String> ids) {
            return byKey(
                    jdbc.sql(READ_RESTRICTED)
                            .param("ids", ids.toArray(String[]::new))
                            .query(JdbcImportStore::restrictedRow)
                            .list(),
                    RestrictedRow::id);
        }

        @Override
        public Map<TokenKey, TokenRow> tokens(Collection<String> sources) {
            return byKey(
                    jdbc.sql(READ_TOKENS)
                            .param("sources", sources.toArray(String[]::new))
                            .query(JdbcImportStore::tokenRow)
                            .list(),
                    TokenRow::key);
        }

        @Override
        public void writeLexicon(List<LexiconRow> rows) {
            batch.batchUpdate(UPSERT_LEXICON, sources(rows.stream().map(JdbcImportStore::lexiconParams)));
            jdbc.sql(DELETE_PHRASES)
                    .param("ids", rows.stream().map(LexiconRow::id).toArray(String[]::new))
                    .update();
            SqlParameterSource[] phrases = sources(rows.stream()
                    .flatMap(row -> row.allowPhrases().stream()
                            .map(phrase -> Map.<String, @Nullable Object>of("entryId", row.id(), "phrase", phrase))));
            if (phrases.length > 0) {
                batch.batchUpdate(INSERT_PHRASE, phrases);
            }
        }

        @Override
        public void writeRestrictedNames(List<RestrictedRow> rows) {
            batch.batchUpdate(UPSERT_RESTRICTED, sources(rows.stream().map(JdbcImportStore::restrictedParams)));
        }

        @Override
        public void writeTokens(List<TokenRow> rows) {
            batch.batchUpdate(UPSERT_TOKEN, sources(rows.stream().map(JdbcImportStore::tokenParams)));
        }

        @Override
        public long recordVersion(String actor, String changeSummary, Map<String, Object> details) {
            long version = jdbc.sql(INSERT_VERSION)
                    .param("creator", actor)
                    .param("summary", changeSummary)
                    .query(Long.class)
                    .single();
            audit.record(actor, AUDIT_ACTION, "lexicon_version:" + version, details);
            return version;
        }
    }

    private static <K, R> Map<K, R> byKey(List<R> rows, Function<R, K> key) {
        Map<K, R> map = new LinkedHashMap<>();
        rows.forEach(row -> map.put(key.apply(row), row));
        return map;
    }

    private static SqlParameterSource[] sources(Stream<? extends Map<String, ? extends @Nullable Object>> rows) {
        return rows.map(MapSqlParameterSource::new).toArray(SqlParameterSource[]::new);
    }

    private static List<String> strings(ResultSet row, String column) throws SQLException {
        Array array = row.getArray(column);
        return array == null ? List.of() : Arrays.asList((String[]) array.getArray());
    }

    static LexiconRow lexiconRow(ResultSet row, int rowNumber) throws SQLException {
        return new LexiconRow(
                row.getString("id"),
                row.getString("term"),
                strings(row, "variants"),
                strings(row, "languages"),
                row.getString("category"),
                row.getString("target_group"),
                row.getString("severity"),
                row.getString("match_mode"),
                row.getInt("fuzzy_tolerance"),
                row.getString("status"),
                row.getString("provenance"),
                row.getString("notes"),
                strings(row, "allow_phrases"));
    }

    static RestrictedRow restrictedRow(ResultSet row, int rowNumber) throws SQLException {
        return new RestrictedRow(
                row.getString("id"),
                row.getString("name"),
                strings(row, "aliases"),
                row.getString("list_type"),
                row.getString("match_rule"),
                strings(row, "qualifiers"),
                strings(row, "exceptions"),
                row.getString("legal_basis"),
                row.getString("owner"),
                row.getObject("review_date", LocalDate.class),
                row.getString("status"));
    }

    static TokenRow tokenRow(ResultSet row, int rowNumber) throws SQLException {
        return new TokenRow(
                row.getString("token"),
                row.getString("kind"),
                row.getString("source"),
                strings(row, "languages"),
                row.getString("licence"));
    }

    private static Map<String, @Nullable Object> lexiconParams(LexiconRow row) {
        Map<String, @Nullable Object> params = new HashMap<>();
        params.put("id", row.id());
        params.put("term", row.term());
        params.put("variants", row.variants().toArray(String[]::new));
        params.put("languages", row.languages().toArray(String[]::new));
        params.put("category", row.category());
        params.put("targetGroup", row.targetGroup());
        params.put("severity", row.severity());
        params.put("matchMode", row.matchMode());
        params.put("fuzzyTolerance", row.fuzzyTolerance());
        params.put("status", row.status());
        params.put("provenance", row.provenance());
        params.put("notes", row.notes());
        return params;
    }

    private static Map<String, @Nullable Object> restrictedParams(RestrictedRow row) {
        return Map.ofEntries(
                Map.entry("id", row.id()),
                Map.entry("name", row.name()),
                Map.entry("aliases", row.aliases().toArray(String[]::new)),
                Map.entry("listType", row.listType()),
                Map.entry("matchRule", row.matchRule()),
                Map.entry("qualifiers", row.qualifiers().toArray(String[]::new)),
                Map.entry("exceptions", row.exceptions().toArray(String[]::new)),
                Map.entry("legalBasis", row.legalBasis()),
                Map.entry("owner", row.owner()),
                Map.entry("reviewDate", row.reviewDate()),
                Map.entry("status", row.status()));
    }

    private static Map<String, @Nullable Object> tokenParams(TokenRow row) {
        return Map.of(
                "token", row.token(),
                "kind", row.kind(),
                "languages", row.languages().toArray(String[]::new),
                "source", row.source(),
                "licence", row.licence());
    }
}
