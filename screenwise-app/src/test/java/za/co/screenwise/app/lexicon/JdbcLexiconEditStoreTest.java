package za.co.screenwise.app.lexicon;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.InOrder;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;
import za.co.screenwise.app.platform.AuditLog;
import za.co.screenwise.core.data.LanguageTag;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;

/** The SQL itself is proven against Postgres by the prof-test stack (ADR 0007). */
class JdbcLexiconEditStoreTest {

    // The curated-id rule of core's LexiconLoader, so a console id survives an export.
    private static final Pattern CURATED_ID = Pattern.compile("LEX-" + LanguageTag.SHAPE + "-[0-9]{1,9}");

    private final JdbcClient jdbc = mock(JdbcClient.class);
    private final JdbcClient.StatementSpec statement = mock(JdbcClient.StatementSpec.class);
    private final JdbcClient.MappedQuerySpec<Long> numbers = mockQuery();
    private final JdbcClient.MappedQuerySpec<JdbcLexiconEditStore.StoredEntry> rows = mockQuery();
    private final TransactionTemplate transaction = mock(TransactionTemplate.class);
    private final AuditLog audit = mock(AuditLog.class);
    private final JdbcLexiconEditStore store = new JdbcLexiconEditStore(jdbc, transaction, audit);

    @SuppressWarnings("unchecked") // Mockito cannot mock a parameterised type without an unchecked cast.
    private static <T> JdbcClient.MappedQuerySpec<T> mockQuery() {
        return mock(JdbcClient.MappedQuerySpec.class);
    }

    JdbcLexiconEditStoreTest() {
        when(jdbc.sql(anyString())).thenReturn(statement);
        when(statement.param(anyString(), any())).thenReturn(statement);
        when(statement.query(Long.class)).thenReturn(numbers);
        when(statement.query(ArgumentMatchers.<RowMapper<JdbcLexiconEditStore.StoredEntry>>any()))
                .thenReturn(rows);
        when(transaction.execute(any())).thenAnswer(call -> {
            TransactionCallback<?> work = call.getArgument(0);
            return work.doInTransaction(mock(TransactionStatus.class));
        });
        doAnswer(call -> {
                    Consumer<TransactionStatus> work = call.getArgument(0);
                    work.accept(mock(TransactionStatus.class));
                    return null;
                })
                .when(transaction)
                .executeWithoutResult(any());
    }

    private static NewTerm term(String... languages) {
        return new NewTerm("zznewterm", List.of(languages), Category.PROFANITY, Optional.empty(), Severity.HIGH);
    }

    private void stored(String status, @Nullable String createdBy) {
        when(rows.optional())
                .thenReturn(Optional.of(new JdbcLexiconEditStore.StoredEntry(
                        "zznewterm", List.of("en"), "PROFANITY", null, "HIGH", status, createdBy)));
    }

    @SuppressWarnings("unchecked")
    private Map<String, @Nullable Object> audited(String actor, String action) {
        ArgumentCaptor<Map<String, ?>> after = ArgumentCaptor.captor();
        verify(audit).record(eq(actor), eq(action), eq("lexicon_entry:LEX-en-0007"), after.capture());
        return (Map<String, @Nullable Object>) after.getValue();
    }

    private List<String> sqlSent() {
        ArgumentCaptor<String> sql = ArgumentCaptor.captor();
        verify(jdbc, atLeastOnce()).sql(sql.capture());
        return sql.getAllValues();
    }

    @Test
    void addLocksTheVersionTableAllocatesTheIdAndInsertsADraftWithItsCreatorAndNoVersion() {
        when(numbers.single()).thenReturn(7L);

        LexiconEditor.Added added = store.add(term("en", "zu"), "editor");

        assertThat(added).isEqualTo(new LexiconEditor.Added("LEX-en-0007"));
        InOrder order = inOrder(jdbc, audit);
        order.verify(jdbc).sql(contains("lock table lexicon_version"));
        order.verify(jdbc).sql(contains("regexp_match"));
        order.verify(jdbc).sql(contains("insert into lexicon_entry"));
        order.verify(audit).record(eq("editor"), eq("lexicon.create"), eq("lexicon_entry:LEX-en-0007"), anyMap());
        verify(statement).param("status", "DRAFT");
        verify(statement).param("createdBy", "editor");
        verify(statement).param("provenance", "console:editor");
        verify(statement, never()).param("status", "ACTIVE");
        assertThat(sqlSent()).noneMatch(sql -> sql.contains("insert into lexicon_version"));
        assertThat(audited("editor", "lexicon.create"))
                .containsEntry("status", "DRAFT")
                .containsEntry("term", "zznewterm");
    }

    @Test
    void activationByAnotherUserLocksReadsTheDraftActivatesVersionsWithBothNamesAndAudits() {
        stored("DRAFT", "editor");
        when(numbers.single()).thenReturn(12L);

        LexiconEditor.Activated activated = store.activate("LEX-en-0007", "approver");

        assertThat(activated).isEqualTo(new LexiconEditor.Activated("LEX-en-0007", 12));
        InOrder order = inOrder(jdbc, audit);
        order.verify(jdbc).sql(contains("lock table lexicon_version"));
        order.verify(jdbc).sql(contains("for update"));
        order.verify(jdbc).sql(contains("update lexicon_entry"));
        order.verify(jdbc).sql(contains("insert into lexicon_version"));
        order.verify(audit).record(eq("approver"), eq("lexicon.activate"), eq("lexicon_entry:LEX-en-0007"), anyMap());
        // The row read and the row update both name the id.
        verify(statement, times(2)).param("id", "LEX-en-0007");
        verify(statement).param("status", "ACTIVE");
        // The two-person pair on the row an auditor reads.
        verify(statement).param("creator", "editor");
        verify(statement).param("approver", "approver");
        assertThat(sqlSent())
                .filteredOn(sql -> sql.contains("insert into lexicon_version"))
                .singleElement()
                .satisfies(insert -> assertThat(insert).contains("created_by").contains("approved_by"));
        assertThat(audited("approver", "lexicon.activate"))
                .containsEntry("status", "ACTIVE")
                .containsEntry("previousStatus", "DRAFT")
                .containsEntry("lexiconVersion", 12L)
                .containsEntry("createdBy", "editor")
                .containsEntry("term", "zznewterm");
    }

    @Test
    void activationByTheCreatorIsRefusedWithTheFixedMessageBeforeAnythingIsWritten() {
        stored("DRAFT", "editor");

        assertThatThrownBy(() -> store.activate("LEX-en-0007", "editor"))
                .isInstanceOf(LexiconEditor.Refused.class)
                .hasMessage(LexiconEditor.OWN_DRAFT);

        assertThat(sqlSent()).noneMatch(sql -> sql.contains("update lexicon_entry") || sql.contains("insert into"));
        verify(audit, never()).record(anyString(), anyString(), anyString(), anyMap());
    }

    @Test
    void anEntryThatIsNotADraftOrDoesNotExistCannotBeActivatedOrRejected() {
        stored("ACTIVE", "editor");
        assertThatThrownBy(() -> store.activate("LEX-en-0007", "approver"))
                .isInstanceOf(LexiconEditor.Refused.class)
                .hasMessage(LexiconEditor.NOT_A_DRAFT);
        assertThatThrownBy(() -> store.reject("LEX-en-0007", "approver"))
                .isInstanceOf(LexiconEditor.Refused.class)
                .hasMessage(LexiconEditor.NOT_A_DRAFT);

        when(rows.optional()).thenReturn(Optional.empty());
        assertThatThrownBy(() -> store.activate("LEX-en-0007", "approver"))
                .isInstanceOf(LexiconEditor.Refused.class)
                .hasMessage(LexiconEditor.NOT_A_DRAFT);
        assertThatThrownBy(() -> store.reject("LEX-en-0007", "approver"))
                .isInstanceOf(LexiconEditor.Refused.class)
                .hasMessage(LexiconEditor.NOT_A_DRAFT);

        assertThat(sqlSent()).noneMatch(sql -> sql.contains("update lexicon_entry") || sql.contains("insert into"));
        verify(audit, never()).record(anyString(), anyString(), anyString(), anyMap());
    }

    @Test
    void aSeededDraftHasNoCreatorSoAnyApproverMayActivateItAndTheVersionNamesTheSeed() {
        stored("DRAFT", null);
        when(numbers.single()).thenReturn(3L);

        store.activate("LEX-en-0007", "approver");

        // The literal the importer writes, so an auditor reads one spelling.
        verify(statement).param("creator", DataImport.Caller.SEED.actor());
        assertThat(DataImport.Caller.SEED.actor()).isEqualTo("seed");
        verify(statement).param("approver", "approver");
    }

    @Test
    void rejectionRetiresTheDraftUnderARowLockOnlyAndWritesNoVersion() {
        stored("DRAFT", "editor");

        store.reject("LEX-en-0007", "approver");

        InOrder order = inOrder(jdbc, audit);
        order.verify(jdbc).sql(contains("for update"));
        order.verify(jdbc).sql(contains("update lexicon_entry"));
        order.verify(audit).record(eq("approver"), eq("lexicon.reject"), eq("lexicon_entry:LEX-en-0007"), anyMap());
        verify(statement).param("status", "RETIRED");
        // Nothing goes live, so the reloader and the seed import are not held up.
        assertThat(sqlSent())
                .noneMatch(sql -> sql.contains("lock table") || sql.contains("insert into lexicon_version"));
        assertThat(audited("approver", "lexicon.reject"))
                .containsEntry("status", "RETIRED")
                .containsEntry("previousStatus", "DRAFT")
                .containsEntry("createdBy", "editor");
    }

    @Test
    void theCreatorMayRejectTheirOwnDraft() {
        stored("DRAFT", "editor");

        store.reject("LEX-en-0007", "editor");

        verify(statement).param("status", "RETIRED");
    }

    @Test
    void draftsAreReadOldestFirstAndTheListNewestFirst() {
        store.drafts();
        store.list();

        List<String> sql = sqlSent();
        assertThat(sql.get(0)).contains("status = 'DRAFT'").contains("order by updated_at, id");
        assertThat(sql.get(1)).doesNotContain("where").contains("order by updated_at desc, id");
    }

    @Test
    void generatedIdsPassTheCuratedIdRule() {
        for (String language : List.of("en", "zu", "nso", "en-ZA", "tsotsitaal")) {
            assertThat(JdbcLexiconEditStore.id(language, 1)).matches(CURATED_ID);
        }
        assertThat(JdbcLexiconEditStore.id("en", 123456789))
                .isEqualTo("LEX-en-123456789")
                .matches(CURATED_ID);
    }
}
