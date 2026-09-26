package za.co.screenwise.app.lexicon;

import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;
import za.co.screenwise.core.data.BenignVocabulary;
import za.co.screenwise.core.data.LexiconEntry;
import za.co.screenwise.core.data.RestrictedName;

/**
 * Rows as the importer compares them with what is stored: one record per table row, holding
 * exactly the columns the import writes, so {@code equals} means "nothing to write". Constants
 * are their names; lists keep file order, except allow-phrases, which are a set and are sorted.
 * None of them prints its text.
 */
final class ImportRows {

    private ImportRows() {}

    /** A {@code lexicon_entry} row and its {@code lexicon_exception} phrases. */
    record LexiconRow(
            String id,
            String term,
            List<String> variants,
            List<String> languages,
            String category,
            @Nullable String targetGroup,
            String severity,
            String matchMode,
            int fuzzyTolerance,
            String status,
            String provenance,
            String notes,
            List<String> allowPhrases) {

        LexiconRow {
            variants = List.copyOf(variants);
            languages = List.copyOf(languages);
            allowPhrases = allowPhrases.stream().sorted().toList();
        }

        @Override
        public String toString() {
            return "LexiconRow[" + id + "]";
        }
    }

    /** A {@code restricted_name} row. */
    record RestrictedRow(
            String id,
            String name,
            List<String> aliases,
            String listType,
            String matchRule,
            List<String> qualifiers,
            List<String> exceptions,
            String legalBasis,
            String owner,
            LocalDate reviewDate,
            String status) {

        RestrictedRow {
            aliases = List.copyOf(aliases);
            qualifiers = List.copyOf(qualifiers);
            exceptions = List.copyOf(exceptions);
        }

        @Override
        public String toString() {
            return "RestrictedRow[" + id + "]";
        }
    }

    /** A {@code benign_vocab} row, keyed by token, kind and source. */
    record TokenRow(String token, String kind, String source, List<String> languages, String licence) {

        TokenRow {
            languages = List.copyOf(languages);
        }

        TokenKey key() {
            return new TokenKey(token, kind, source);
        }

        @Override
        public String toString() {
            return "TokenRow[" + kind + ", " + source + "]";
        }
    }

    /** The primary key of {@code benign_vocab}. */
    record TokenKey(String token, String kind, String source) {
        @Override
        public String toString() {
            return "TokenKey[" + kind + ", " + source + "]";
        }
    }

    /** The row an imported entry becomes: its provenance carries the importer's prefix. */
    static LexiconRow lexicon(LexiconEntry entry) {
        return new LexiconRow(
                entry.id(),
                entry.term(),
                entry.variants(),
                entry.languages(),
                entry.category().name(),
                entry.targetGroup().map(Enum::name).orElse(null),
                entry.severity().name(),
                entry.matchMode().name(),
                entry.fuzzyTolerance(),
                entry.status().name(),
                DataImport.PROVENANCE_PREFIX + entry.provenance(),
                entry.notes(),
                entry.allowPhrases());
    }

    static RestrictedRow restricted(RestrictedName name) {
        return new RestrictedRow(
                name.id(),
                name.name(),
                name.aliases(),
                name.listType().name(),
                name.matchRule().name(),
                name.qualifiers(),
                name.exceptions(),
                name.legalBasis(),
                name.owner(),
                name.reviewDate(),
                name.status().name());
    }

    static List<TokenRow> tokens(BenignVocabulary vocabulary) {
        return vocabulary.tokens().stream()
                .map(token -> new TokenRow(
                        token,
                        vocabulary.kind().name(),
                        vocabulary.source(),
                        vocabulary.languages(),
                        vocabulary.licence()))
                .toList();
    }
}
