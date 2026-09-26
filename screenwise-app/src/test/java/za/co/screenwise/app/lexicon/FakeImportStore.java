package za.co.screenwise.app.lexicon;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import za.co.screenwise.app.lexicon.ImportRows.LexiconRow;
import za.co.screenwise.app.lexicon.ImportRows.RestrictedRow;
import za.co.screenwise.app.lexicon.ImportRows.TokenKey;
import za.co.screenwise.app.lexicon.ImportRows.TokenRow;

/** Tables in memory; records every write and version so tests can prove what was, and was not, written. */
final class FakeImportStore implements ImportStore, ImportStore.Transaction {

    record Version(long version, String actor, String summary, Map<String, Object> audit) {}

    final Map<String, LexiconRow> lexicon = new LinkedHashMap<>();
    final Map<String, RestrictedRow> restrictedNames = new LinkedHashMap<>();
    final Map<TokenKey, TokenRow> tokens = new LinkedHashMap<>();
    final List<Object> writes = new ArrayList<>();
    final List<Version> versions = new ArrayList<>();
    int transactions;

    @Override
    public <T> T locked(Function<Transaction, T> work) {
        transactions++;
        return work.apply(this);
    }

    @Override
    public Map<String, LexiconRow> lexicon(Collection<String> ids) {
        Map<String, LexiconRow> found = new LinkedHashMap<>();
        ids.stream().filter(lexicon::containsKey).forEach(id -> found.put(id, lexicon.get(id)));
        return found;
    }

    @Override
    public Map<String, RestrictedRow> restrictedNames(Collection<String> ids) {
        Map<String, RestrictedRow> found = new LinkedHashMap<>();
        ids.stream().filter(restrictedNames::containsKey).forEach(id -> found.put(id, restrictedNames.get(id)));
        return found;
    }

    @Override
    public Map<TokenKey, TokenRow> tokens(Collection<String> sources) {
        Map<TokenKey, TokenRow> found = new LinkedHashMap<>();
        tokens.forEach((key, row) -> {
            if (sources.contains(key.source())) {
                found.put(key, row);
            }
        });
        return found;
    }

    @Override
    public void writeLexicon(List<LexiconRow> rows) {
        rows.forEach(row -> lexicon.put(row.id(), row));
        writes.addAll(rows);
    }

    @Override
    public void writeRestrictedNames(List<RestrictedRow> rows) {
        rows.forEach(row -> restrictedNames.put(row.id(), row));
        writes.addAll(rows);
    }

    @Override
    public void writeTokens(List<TokenRow> rows) {
        rows.forEach(row -> tokens.put(row.key(), row));
        writes.addAll(rows);
    }

    @Override
    public long recordVersion(String actor, String changeSummary, Map<String, Object> audit) {
        long version = versions.size() + 2L;
        versions.add(new Version(version, actor, changeSummary, audit));
        return version;
    }
}
