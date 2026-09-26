package za.co.screenwise.app.lexicon;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import za.co.screenwise.core.data.BenignVocabulary;
import za.co.screenwise.core.data.LexiconEntry;
import za.co.screenwise.core.data.RestrictedName;

/**
 * Writes seed data with explicit SQL in one transaction. The version table is locked first, so two
 * instances seeding at once take turns instead of racing for the same version number.
 */
@Component
class JdbcSeedStore implements SeedStore {

    /** The actor a seed import writes on its lexicon version; console users may not take the name. */
    static final String SEED = "seed";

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

    private static final String INSERT_EXCEPTION = """
            insert into lexicon_exception (entry_id, phrase) values (:entryId, :phrase)
            on conflict do nothing
            """;

    private static final String UPSERT_RESTRICTED_NAME = """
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

    private static final String INSERT_TOKEN = """
            insert into benign_vocab (token, kind, languages, source, licence)
            values (:token, :kind, :languages, :source, :licence)
            on conflict (token, kind, source) do update set
                languages = excluded.languages, licence = excluded.licence
            """;

    private final JdbcClient jdbc;
    private final NamedParameterJdbcTemplate batch;
    private final TransactionTemplate transaction;

    JdbcSeedStore(JdbcClient jdbc, NamedParameterJdbcTemplate batch, TransactionTemplate transaction) {
        this.jdbc = jdbc;
        this.batch = batch;
        this.transaction = transaction;
    }

    @Override
    public long save(SeedData data, String changeSummary) {
        Long version = transaction.execute(status -> {
            jdbc.sql("lock table lexicon_version in exclusive mode").update();
            batch.batchUpdate(UPSERT_LEXICON, rows(data.lexicon().stream().map(JdbcSeedStore::lexicon)));
            List<String> ids = data.lexicon().stream().map(LexiconEntry::id).toList();
            if (!ids.isEmpty()) {
                jdbc.sql("delete from lexicon_exception where entry_id in (:ids)")
                        .param("ids", ids)
                        .update();
            }
            batch.batchUpdate(
                    INSERT_EXCEPTION,
                    rows(data.lexicon().stream()
                            .flatMap(entry -> entry.allowPhrases().stream()
                                    .map(phrase -> Map.<String, Object>of("entryId", entry.id(), "phrase", phrase)))));
            batch.batchUpdate(
                    UPSERT_RESTRICTED_NAME, rows(data.restrictedNames().stream().map(JdbcSeedStore::restrictedName)));
            batch.batchUpdate(
                    INSERT_TOKEN,
                    rows(data.vocabularies().stream()
                            .flatMap(vocabulary ->
                                    vocabulary.tokens().stream().map(token -> token(vocabulary, token)))));
            return jdbc.sql("""
                            insert into lexicon_version (version, created_by, change_summary)
                            select max(version) + 1, :creator, :summary from lexicon_version
                            returning version
                            """)
                    .param("creator", SEED)
                    .param("summary", changeSummary)
                    .query(Long.class)
                    .single();
        });
        if (version == null) {
            throw new IllegalStateException("seed transaction returned no version");
        }
        return version;
    }

    private static SqlParameterSource[] rows(Stream<? extends Map<String, ? extends @Nullable Object>> rows) {
        return rows.map(MapSqlParameterSource::new).toArray(SqlParameterSource[]::new);
    }

    private static Map<String, @Nullable Object> lexicon(LexiconEntry entry) {
        Map<String, @Nullable Object> row = new HashMap<>();
        row.put("id", entry.id());
        row.put("term", entry.term());
        row.put("variants", entry.variants().toArray(String[]::new));
        row.put("languages", entry.languages().toArray(String[]::new));
        row.put("category", entry.category().name());
        row.put("targetGroup", entry.targetGroup().map(Enum::name).orElse(null));
        row.put("severity", entry.severity().name());
        row.put("matchMode", entry.matchMode().name());
        row.put("fuzzyTolerance", entry.fuzzyTolerance());
        row.put("status", entry.status().name());
        row.put("provenance", entry.provenance());
        row.put("notes", entry.notes());
        return row;
    }

    private static Map<String, Object> restrictedName(RestrictedName name) {
        return Map.ofEntries(
                Map.entry("id", name.id()),
                Map.entry("name", name.name()),
                Map.entry("aliases", name.aliases().toArray(String[]::new)),
                Map.entry("listType", name.listType().name()),
                Map.entry("matchRule", name.matchRule().name()),
                Map.entry("qualifiers", name.qualifiers().toArray(String[]::new)),
                Map.entry("exceptions", name.exceptions().toArray(String[]::new)),
                Map.entry("legalBasis", name.legalBasis()),
                Map.entry("owner", name.owner()),
                Map.entry("reviewDate", name.reviewDate()),
                Map.entry("status", name.status().name()));
    }

    private static Map<String, Object> token(BenignVocabulary vocabulary, String token) {
        return Map.of(
                "token", token,
                "kind", vocabulary.kind().name(),
                "languages", vocabulary.languages().toArray(String[]::new),
                "source", vocabulary.source(),
                "licence", vocabulary.licence());
    }
}
