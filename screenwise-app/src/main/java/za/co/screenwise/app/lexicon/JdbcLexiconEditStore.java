package za.co.screenwise.app.lexicon;

import java.sql.Array;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import za.co.screenwise.app.platform.AuditLog;
import za.co.screenwise.core.data.EntryStatus;
import za.co.screenwise.core.data.MatchMode;

/**
 * Explicit SQL for console lexicon edits. Adding and activating lock the version table first, as
 * the seed import does, so ids and version numbers are allocated one writer at a time; the insert
 * into {@code lexicon_version} fires the NOTIFY that makes every instance reload. Rejecting locks
 * only its row: nothing goes live.
 *
 * <p>The creator check compares {@code created_by} with the approver's login name. When console
 * logins move to OIDC (Phase 2) the comparison must move to a stable subject, not a display name.
 */
@Component
class JdbcLexiconEditStore implements LexiconEditStore {

    // The literal JdbcSeedStore writes as a version's creator, for rows that have no console creator.
    static final String SEED = "seed";

    // Ids are unique across languages, so the number is the highest in the whole table plus one.
    private static final String NEXT_NUMBER = """
            select coalesce(max((regexp_match(id, '-([0-9]+)$'))[1]::bigint), 0) + 1 from lexicon_entry
            """;

    private static final String INSERT_DRAFT = """
            insert into lexicon_entry (id, term, variants, languages, category, target_group, severity,
                                       match_mode, fuzzy_tolerance, status, provenance, notes, created_by)
            values (:id, :term, '{}', :languages, :category, :targetGroup, :severity,
                    :matchMode, 0, :status, :provenance, '', :createdBy)
            """;

    // Row-locked, so two approvers deciding the same draft at once serialise and the second sees
    // the first's status.
    private static final String ENTRY_FOR_UPDATE = """
            select term, languages, category, target_group, severity, status, created_by
            from lexicon_entry where id = :id for update
            """;

    private static final String SET_STATUS = """
            update lexicon_entry set status = :status, updated_at = now() where id = :id
            """;

    private static final String NEW_VERSION = """
            insert into lexicon_version (version, created_by, approved_by, change_summary)
            select max(version) + 1, :creator, :approver, :summary from lexicon_version
            returning version
            """;

    private static final String COLUMNS = "id, term, category, severity, status, created_by";

    private static final String LIST = "select " + COLUMNS + " from lexicon_entry order by updated_at desc, id";

    private static final String DRAFTS =
            "select " + COLUMNS + " from lexicon_entry where status = 'DRAFT' order by updated_at, id";

    /** A row as read for a decision; package-private so the store's tests can hand one back. */
    record StoredEntry(
            String term,
            List<String> languages,
            String category,
            @Nullable String targetGroup,
            String severity,
            String status,
            @Nullable String createdBy) {

        @Override
        public String toString() {
            return "StoredEntry[status=" + status + "]";
        }
    }

    private final JdbcClient jdbc;
    private final TransactionTemplate transaction;
    private final AuditLog audit;

    JdbcLexiconEditStore(JdbcClient jdbc, TransactionTemplate transaction, AuditLog audit) {
        this.jdbc = jdbc;
        this.transaction = transaction;
        this.audit = audit;
    }

    @Override
    public LexiconEditor.Added add(NewTerm term, String editor) {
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
                    .param("createdBy", editor)
                    .update();
            Map<String, @Nullable Object> after = entry(
                    term.term(),
                    term.languages(),
                    term.category().name(),
                    term.targetGroup().map(Enum::name).orElse(null),
                    term.severity().name(),
                    EntryStatus.DRAFT,
                    editor);
            audit.record(editor, "lexicon.create", entity(id), after);
            return new LexiconEditor.Added(id);
        });
        return Objects.requireNonNull(added, "lexicon add returned nothing");
    }

    @Override
    public LexiconEditor.Activated activate(String id, String approver) {
        LexiconEditor.Activated activated = transaction.execute(status -> {
            jdbc.sql("lock table lexicon_version in exclusive mode").update();
            StoredEntry draft = draft(id);
            if (approver.equals(draft.createdBy())) {
                throw new LexiconEditor.Refused(LexiconEditor.OWN_DRAFT);
            }
            setStatus(id, EntryStatus.ACTIVE);
            long version = jdbc.sql(NEW_VERSION)
                    .param("creator", draft.createdBy() == null ? SEED : draft.createdBy())
                    .param("approver", approver)
                    .param("summary", "console: " + id + " activated")
                    .query(Long.class)
                    .single();
            Map<String, @Nullable Object> after = after(draft, EntryStatus.ACTIVE);
            after.put("lexiconVersion", version);
            audit.record(approver, "lexicon.activate", entity(id), after);
            return new LexiconEditor.Activated(id, version);
        });
        return Objects.requireNonNull(activated, "lexicon activation returned nothing");
    }

    @Override
    public void reject(String id, String approver) {
        transaction.executeWithoutResult(status -> {
            StoredEntry draft = draft(id);
            setStatus(id, EntryStatus.RETIRED);
            audit.record(approver, "lexicon.reject", entity(id), after(draft, EntryStatus.RETIRED));
        });
    }

    @Override
    public List<LexiconEditor.Entry> list() {
        return entries(LIST);
    }

    @Override
    public List<LexiconEditor.Entry> drafts() {
        return entries(DRAFTS);
    }

    private List<LexiconEditor.Entry> entries(String sql) {
        return jdbc.sql(sql)
                .query((row, rowNumber) -> new LexiconEditor.Entry(
                        row.getString("id"),
                        row.getString("term"),
                        row.getString("category"),
                        row.getString("severity"),
                        row.getString("status"),
                        row.getString("created_by")))
                .list();
    }

    /** The row, locked, if it is a DRAFT; the same refusal whether it is missing or already decided. */
    private StoredEntry draft(String id) {
        return jdbc.sql(ENTRY_FOR_UPDATE)
                .param("id", id)
                .query((row, rowNumber) -> new StoredEntry(
                        row.getString("term"),
                        strings(row.getArray("languages")),
                        row.getString("category"),
                        row.getString("target_group"),
                        row.getString("severity"),
                        row.getString("status"),
                        row.getString("created_by")))
                .optional()
                .filter(entry -> EntryStatus.DRAFT.name().equals(entry.status()))
                .orElseThrow(() -> new LexiconEditor.Refused(LexiconEditor.NOT_A_DRAFT));
    }

    private void setStatus(String id, EntryStatus status) {
        jdbc.sql(SET_STATUS).param("status", status.name()).param("id", id).update();
    }

    private static String entity(String id) {
        return "lexicon_entry:" + id;
    }

    private static List<String> strings(Array array) throws SQLException {
        try {
            return List.of((String[]) array.getArray());
        } finally {
            array.free();
        }
    }

    /** {@code LEX-<lang>-<number>}, the number zero-padded to four digits like curated ids. */
    static String id(String language, long number) {
        return "LEX-" + language + "-" + String.format(Locale.ROOT, "%04d", number);
    }

    private static Map<String, @Nullable Object> after(StoredEntry draft, EntryStatus status) {
        Map<String, @Nullable Object> after = entry(
                draft.term(),
                draft.languages(),
                draft.category(),
                draft.targetGroup(),
                draft.severity(),
                status,
                draft.createdBy());
        // The log is append-only and has no "before" column, so the transition is recorded here.
        after.put("previousStatus", draft.status());
        return after;
    }

    // The audit log is the lexicon's history, so it carries the term; reading it belongs to the
    // auditor role (design 14, "Access control"). Decision audits carry ids only.
    private static Map<String, @Nullable Object> entry(
            String term,
            List<String> languages,
            String category,
            @Nullable String targetGroup,
            String severity,
            EntryStatus status,
            @Nullable String createdBy) {
        Map<String, @Nullable Object> entry = new LinkedHashMap<>();
        entry.put("term", term);
        entry.put("languages", languages);
        entry.put("category", category);
        entry.put("targetGroup", targetGroup);
        entry.put("severity", severity);
        entry.put("matchMode", MatchMode.WHOLE_WORD.name());
        entry.put("status", status.name());
        entry.put("createdBy", createdBy);
        return entry;
    }
}
