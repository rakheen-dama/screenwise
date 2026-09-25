package za.co.screenwise.app.lexicon;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import za.co.screenwise.app.platform.AuditLog;
import za.co.screenwise.core.data.EntryStatus;
import za.co.screenwise.core.data.MatchMode;

/**
 * Explicit SQL for console lexicon edits. The version table is locked first, as the seed import
 * does, so ids and version numbers are allocated one writer at a time, and the insert into {@code
 * lexicon_version} fires the NOTIFY that makes every instance reload.
 */
@Component
class JdbcLexiconEditStore implements LexiconEditStore {

    // Ids are unique across languages, so the number is the highest in the whole table plus one.
    private static final String NEXT_NUMBER = """
            select coalesce(max((regexp_match(id, '-([0-9]+)$'))[1]::bigint), 0) + 1 from lexicon_entry
            """;

    private static final String INSERT_DRAFT = """
            insert into lexicon_entry (id, term, variants, languages, category, target_group, severity,
                                       match_mode, fuzzy_tolerance, status, provenance, notes)
            values (:id, :term, '{}', :languages, :category, :targetGroup, :severity,
                    :matchMode, 0, :status, :provenance, '')
            """;

    private static final String ACTIVATE = """
            update lexicon_entry set status = :status, updated_at = now() where id = :id
            """;

    // approved_by stays empty: the skeleton activates without the second approver it will require.
    private static final String NEW_VERSION = """
            insert into lexicon_version (version, created_by, change_summary)
            select max(version) + 1, :editor, :summary from lexicon_version
            returning version
            """;

    private static final String LIST = """
            select id, term, category, severity, status from lexicon_entry order by updated_at desc, id
            """;

    private final JdbcClient jdbc;
    private final TransactionTemplate transaction;
    private final AuditLog audit;

    JdbcLexiconEditStore(JdbcClient jdbc, TransactionTemplate transaction, AuditLog audit) {
        this.jdbc = jdbc;
        this.transaction = transaction;
        this.audit = audit;
    }

    @Override
    public LexiconEditor.Added addAndActivate(NewTerm term, String editor) {
        LexiconEditor.Added added = transaction.execute(status -> {
            jdbc.sql("lock table lexicon_version in exclusive mode").update();
            long number = jdbc.sql(NEXT_NUMBER).query(Long.class).single();
            String id = id(term.languages().getFirst(), number);
            jdbc.sql(INSERT_DRAFT)
                    .param("id", id)
                    .param("term", term.term())
                    .param("languages", term.languages().toArray(String[]::new))
                    .param("category", term.category().name())
                    .param("targetGroup", term.targetGroup().map(Enum::name).orElse(null))
                    .param("severity", term.severity().name())
                    .param("matchMode", MatchMode.WHOLE_WORD.name())
                    .param("status", EntryStatus.DRAFT.name())
                    .param("provenance", "console:" + editor)
                    .update();
            audit.record(editor, "lexicon.create", "lexicon_entry:" + id, entry(term, EntryStatus.DRAFT));
            jdbc.sql(ACTIVATE)
                    .param("status", EntryStatus.ACTIVE.name())
                    .param("id", id)
                    .update();
            long version = jdbc.sql(NEW_VERSION)
                    .param("editor", editor)
                    .param("summary", "console: " + id + " added and activated without second approval (skeleton)")
                    .query(Long.class)
                    .single();
            Map<String, @Nullable Object> after = entry(term, EntryStatus.ACTIVE);
            after.put("lexiconVersion", version);
            audit.record(editor, "lexicon.activate", "lexicon_entry:" + id, after);
            return new LexiconEditor.Added(id, version);
        });
        if (added == null) {
            throw new IllegalStateException("lexicon add returned nothing");
        }
        return added;
    }

    @Override
    public List<LexiconEditor.Entry> list() {
        return jdbc.sql(LIST)
                .query((row, rowNumber) -> new LexiconEditor.Entry(
                        row.getString("id"),
                        row.getString("term"),
                        row.getString("category"),
                        row.getString("severity"),
                        row.getString("status")))
                .list();
    }

    /** {@code LEX-<lang>-<number>}, the number zero-padded to four digits like curated ids. */
    static String id(String language, long number) {
        return "LEX-" + language + "-" + String.format(Locale.ROOT, "%04d", number);
    }

    // The audit log is the lexicon's history, so it carries the term; reading it belongs to the
    // auditor role (design 14, "Access control"). Decision audits carry ids only.
    private static Map<String, @Nullable Object> entry(NewTerm term, EntryStatus status) {
        Map<String, @Nullable Object> entry = new LinkedHashMap<>();
        entry.put("term", term.term());
        entry.put("languages", term.languages());
        entry.put("category", term.category().name());
        entry.put("targetGroup", term.targetGroup().map(Enum::name).orElse(null));
        entry.put("severity", term.severity().name());
        entry.put("matchMode", MatchMode.WHOLE_WORD.name());
        entry.put("status", status.name());
        return entry;
    }
}
