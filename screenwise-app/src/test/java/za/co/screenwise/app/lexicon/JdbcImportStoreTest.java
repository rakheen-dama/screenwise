package za.co.screenwise.app.lexicon;

import static org.assertj.core.api.Assertions.assertThat;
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
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.InOrder;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;
import za.co.screenwise.app.lexicon.ImportRows.LexiconRow;
import za.co.screenwise.app.lexicon.ImportRows.RestrictedRow;
import za.co.screenwise.app.platform.AuditLog;

/** The SQL itself is proven against Postgres by the prof-test stack (ADR 0007); this proves what it is given. */
class JdbcImportStoreTest {

    private final JdbcClient jdbc = mock(JdbcClient.class);
    private final JdbcClient.StatementSpec statement = mock(JdbcClient.StatementSpec.class);
    private final NamedParameterJdbcTemplate batch = mock(NamedParameterJdbcTemplate.class);
    private final TransactionTemplate transaction = mock(TransactionTemplate.class);
    private final AuditLog audit = mock(AuditLog.class);
    private final JdbcImportStore store = new JdbcImportStore(jdbc, batch, transaction, audit);

    @SuppressWarnings("unchecked") // Mockito cannot mock a parameterised type without an unchecked cast.
    private static <T> JdbcClient.MappedQuerySpec<T> mockQuery() {
        return mock(JdbcClient.MappedQuerySpec.class);
    }

    JdbcImportStoreTest() {
        when(jdbc.sql(anyString())).thenReturn(statement);
        when(statement.param(anyString(), any())).thenReturn(statement);
        doAnswer(call -> {
                    TransactionCallback<?> work = call.getArgument(0);
                    return work.doInTransaction(mock(TransactionStatus.class));
                })
                .when(transaction)
                .execute(any());
    }

    private static LexiconRow row(String id, List<String> phrases) {
        return new LexiconRow(
                id,
                "zzterm",
                List.of(),
                List.of("en"),
                "PROFANITY",
                null,
                "HIGH",
                "WHOLE_WORD",
                0,
                "ACTIVE",
                "import:synthetic fixture",
                "",
                phrases);
    }

    @Test
    void everyTransactionTakesTheVersionLockFirst() {
        store.locked(tx -> "done");

        verify(jdbc).sql("lock table lexicon_version in exclusive mode");
    }

    @Test
    void readsPassIdsAndSourcesAsOneArray() {
        JdbcClient.MappedQuerySpec<Object> query = mockQuery();
        when(statement.query(ArgumentMatchers.<RowMapper<Object>>any())).thenReturn(query);
        when(query.list()).thenReturn(List.of());

        store.locked(tx -> {
            tx.lexicon(List.of("LEX-zz-0001", "LEX-zz-0002"));
            tx.restrictedNames(List.of("RN-0001"));
            tx.tokens(List.of("synthetic fixture"));
            return "done";
        });

        verify(jdbc).sql(contains("where e.id = any(:ids)"));
        verify(statement).param("ids", new String[] {"LEX-zz-0001", "LEX-zz-0002"});
        verify(statement).param("ids", new String[] {"RN-0001"});
        verify(statement).param("sources", new String[] {"synthetic fixture"});
    }

    @Test
    void writingLexiconRowsReplacesTheirPhrasesOnly() {
        store.locked(tx -> {
            tx.writeLexicon(List.of(row("LEX-zz-0001", List.of("zz one", "zz two")), row("LEX-zz-0002", List.of())));
            return "done";
        });

        verify(batch).batchUpdate(contains("insert into lexicon_entry"), any(SqlParameterSource[].class));
        verify(jdbc).sql("delete from lexicon_exception where entry_id = any(:ids)");
        verify(statement).param("ids", new String[] {"LEX-zz-0001", "LEX-zz-0002"});
        ArgumentCaptor<SqlParameterSource[]> phrases = ArgumentCaptor.forClass(SqlParameterSource[].class);
        verify(batch).batchUpdate(contains("insert into lexicon_exception"), phrases.capture());
        assertThat(phrases.getValue())
                .hasSize(2)
                .allSatisfy(phrase -> assertThat(phrase.getValue("entryId")).isEqualTo("LEX-zz-0001"));
    }

    @Test
    void noPhrasesMeansNoPhraseInsert() {
        store.locked(tx -> {
            tx.writeLexicon(List.of(row("LEX-zz-0002", List.of())));
            return "done";
        });

        verify(batch, never()).batchUpdate(contains("lexicon_exception"), any(SqlParameterSource[].class));
    }

    @Test
    void theUpsertNeverTouchesTheConsoleDrafter() {
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        store.locked(tx -> {
            tx.writeLexicon(List.of(row("LEX-zz-0001", List.of())));
            tx.writeRestrictedNames(List.of(new RestrictedRow(
                    "RN-0001",
                    "zzbrand",
                    List.of(),
                    "CLIENT_BRAND",
                    "CONTAINS_WORD",
                    List.of(),
                    List.of(),
                    "synthetic fixture",
                    "engineering",
                    LocalDate.parse("2027-01-01"),
                    "ACTIVE")));
            return "done";
        });

        verify(batch, atLeastOnce()).batchUpdate(sql.capture(), any(SqlParameterSource[].class));
        assertThat(sql.getAllValues()).noneMatch(text -> text.contains("created_by"));
    }

    @Test
    void theVersionIsRecordedThenAuditedUnderIt() {
        JdbcClient.MappedQuerySpec<Long> version = mockQuery();
        when(statement.query(Long.class)).thenReturn(version);
        when(version.single()).thenReturn(7L);
        Map<String, Object> details = Map.of("lexiconInserted", List.of("LEX-zz-0001"));

        long recorded = store.locked(tx -> tx.recordVersion("import", "import: 1 lexicon entries", details));

        assertThat(recorded).isEqualTo(7L);
        InOrder order = inOrder(jdbc, audit);
        order.verify(jdbc).sql(contains("insert into lexicon_version"));
        order.verify(audit).record("import", "data.import", "lexicon_version:7", details);
        verify(statement).param("creator", "import");
        verify(audit, never()).record(eq("seed"), anyString(), anyString(), anyMap());
    }
}
