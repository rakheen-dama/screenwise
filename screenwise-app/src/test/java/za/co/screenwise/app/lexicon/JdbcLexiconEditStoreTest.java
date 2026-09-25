package za.co.screenwise.app.lexicon;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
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
        // First the next id number, then the new lexicon version.
        when(numbers.single()).thenReturn(7L, 12L);
        when(transaction.execute(any())).thenAnswer(call -> {
            TransactionCallback<?> work = call.getArgument(0);
            return work.doInTransaction(mock(TransactionStatus.class));
        });
    }

    private static NewTerm term(String... languages) {
        return new NewTerm("zznewterm", List.of(languages), Category.PROFANITY, Optional.empty(), Severity.HIGH);
    }

    @Test
    void locksTheVersionTableBeforeAllocatingAnythingThenInsertsDraftActivatesAndVersions() {
        LexiconEditor.Added added = store.addAndActivate(term("en", "zu"), "editor");

        assertThat(added).isEqualTo(new LexiconEditor.Added("LEX-en-0007", 12));
        InOrder order = inOrder(jdbc, audit);
        order.verify(jdbc).sql(contains("lock table lexicon_version"));
        order.verify(jdbc).sql(contains("regexp_match"));
        order.verify(jdbc).sql(contains("insert into lexicon_entry"));
        order.verify(audit).record(eq("editor"), eq("lexicon.create"), eq("lexicon_entry:LEX-en-0007"), anyMap());
        order.verify(jdbc).sql(contains("update lexicon_entry"));
        order.verify(jdbc).sql(contains("insert into lexicon_version"));
        order.verify(audit).record(eq("editor"), eq("lexicon.activate"), eq("lexicon_entry:LEX-en-0007"), anyMap());
        verify(statement).param("status", "DRAFT");
        verify(statement).param("status", "ACTIVE");
        verify(statement).param("provenance", "console:editor");
        verify(statement).param("editor", "editor");
    }

    @Test
    void theVersionRowNeverClaimsASecondApprover() {
        store.addAndActivate(term("en"), "editor");

        ArgumentCaptor<String> sql = ArgumentCaptor.captor();
        verify(jdbc, atLeastOnce()).sql(sql.capture());
        assertThat(sql.getAllValues())
                .filteredOn(statement -> statement.contains("insert into lexicon_version"))
                .singleElement()
                .satisfies(insert -> assertThat(insert).doesNotContain("approved_by"));
        verify(statement).param(eq("summary"), contains("without second approval"));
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
