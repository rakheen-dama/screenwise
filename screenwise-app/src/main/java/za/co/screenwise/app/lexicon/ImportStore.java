package za.co.screenwise.app.lexicon;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/** Where {@link DataImport} reads the stored rows and writes the changed ones. Implementations are thread-safe. */
interface ImportStore {

    /**
     * Runs {@code work} in one transaction holding the lexicon version lock, so two imports take
     * turns and a snapshot never sees half an import. Anything {@code work} throws rolls it back.
     */
    <T> T locked(Function<Transaction, T> work);

    /** Reads and writes inside {@link #locked}. */
    interface Transaction {

        /** The stored lexicon rows with these ids, with their phrases. */
        Map<String, ImportRows.LexiconRow> lexicon(Collection<String> ids);

        /** The stored restricted-name rows with these ids. */
        Map<String, ImportRows.RestrictedRow> restrictedNames(Collection<String> ids);

        /** Every stored vocabulary row from these sources. */
        Map<ImportRows.TokenKey, ImportRows.TokenRow> tokens(Collection<String> sources);

        /** Inserts or replaces these rows, their phrases included. */
        void writeLexicon(List<ImportRows.LexiconRow> rows);

        void writeRestrictedNames(List<ImportRows.RestrictedRow> rows);

        void writeTokens(List<ImportRows.TokenRow> rows);

        /**
         * Inserts the next lexicon version (its NOTIFY reaches every instance on commit) and an
         * {@code audit_log} row {@code data.import} on {@code lexicon_version:<version>}.
         *
         * @param audit counts and ids only, never text
         * @return the new version
         */
        long recordVersion(String actor, String changeSummary, Map<String, Object> audit);
    }
}
