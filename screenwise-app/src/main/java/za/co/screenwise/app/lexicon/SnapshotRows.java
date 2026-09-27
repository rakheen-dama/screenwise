package za.co.screenwise.app.lexicon;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import za.co.screenwise.app.policy.PolicyProfileJson;
import za.co.screenwise.core.data.BenignVocabulary;
import za.co.screenwise.core.data.EntryStatus;
import za.co.screenwise.core.data.LexiconEntry;
import za.co.screenwise.core.data.MatchMode;
import za.co.screenwise.core.data.RestrictedListType;
import za.co.screenwise.core.data.RestrictedMatchRule;
import za.co.screenwise.core.data.RestrictedName;
import za.co.screenwise.core.data.VocabularyKind;
import za.co.screenwise.core.policy.PolicyProfile;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;
import za.co.screenwise.core.taxonomy.TargetGroup;

/**
 * Table rows as read, and their mapping to the core data types. Enum columns are stored as names;
 * one that no longer names a constant fails the load rather than being skipped.
 */
final class SnapshotRows {

    private SnapshotRows() {}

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
            List<String> allowPhrases,
            String status,
            String provenance,
            String notes) {

        @Override
        public String toString() {
            return "LexiconRow[id=" + id + "]";
        }
    }

    record RestrictedNameRow(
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

        @Override
        public String toString() {
            return "RestrictedNameRow[id=" + id + "]";
        }
    }

    record VocabularyRow(String token, String kind, List<String> languages, String source, String licence) {

        @Override
        public String toString() {
            return "VocabularyRow[kind=" + kind + ", source=" + source + "]";
        }
    }

    record PolicyProfileRow(String name, long version, String rules) {

        @Override
        public String toString() {
            return "PolicyProfileRow[name=" + name + ", version=" + version + "]";
        }
    }

    static PolicyProfile policyProfile(PolicyProfileRow row) {
        try {
            return PolicyProfileJson.parse(row.name(), row.version(), row.rules());
        } catch (IllegalArgumentException e) {
            // The parser names the row and the field, never a value.
            throw new SnapshotLoadException(Objects.requireNonNullElse(
                    e.getMessage(), "policy_profile " + row.name() + " version " + row.version() + ": rules"));
        }
    }

    static LexiconEntry lexiconEntry(LexiconRow row) {
        String where = "lexicon_entry " + row.id();
        return new LexiconEntry(
                row.id(),
                row.term(),
                row.variants(),
                row.languages(),
                constant(Category.class, row.category(), where, "category"),
                Optional.ofNullable(row.targetGroup())
                        .map(value -> constant(TargetGroup.class, value, where, "target_group")),
                constant(Severity.class, row.severity(), where, "severity"),
                constant(MatchMode.class, row.matchMode(), where, "match_mode"),
                row.fuzzyTolerance(),
                row.allowPhrases(),
                constant(EntryStatus.class, row.status(), where, "status"),
                row.provenance(),
                row.notes());
    }

    static RestrictedName restrictedName(RestrictedNameRow row) {
        String where = "restricted_name " + row.id();
        return new RestrictedName(
                row.id(),
                row.name(),
                row.aliases(),
                constant(RestrictedListType.class, row.listType(), where, "list_type"),
                constant(RestrictedMatchRule.class, row.matchRule(), where, "match_rule"),
                row.qualifiers(),
                row.exceptions(),
                row.legalBasis(),
                row.owner(),
                row.reviewDate(),
                constant(EntryStatus.class, row.status(), where, "status"));
    }

    /** Groups tokens back into one vocabulary per kind, source, licence and language list, in row order. */
    static List<BenignVocabulary> vocabularies(List<VocabularyRow> rows) {
        record Key(String kind, List<String> languages, String source, String licence) {}
        Map<Key, List<String>> tokens = new LinkedHashMap<>();
        for (VocabularyRow row : rows) {
            tokens.computeIfAbsent(
                            new Key(row.kind(), row.languages(), row.source(), row.licence()), key -> new ArrayList<>())
                    .add(row.token());
        }
        List<BenignVocabulary> vocabularies = new ArrayList<>();
        tokens.forEach((key, list) -> vocabularies.add(new BenignVocabulary(
                constant(VocabularyKind.class, key.kind(), "benign_vocab " + key.source(), "kind"),
                key.languages(),
                key.source(),
                key.licence(),
                list)));
        return vocabularies;
    }

    private static <E extends Enum<E>> E constant(Class<E> type, String value, String where, String column) {
        try {
            return Enum.valueOf(type, value);
        } catch (IllegalArgumentException e) {
            throw new SnapshotLoadException(where + ": " + column + " is not a known " + type.getSimpleName());
        }
    }
}
