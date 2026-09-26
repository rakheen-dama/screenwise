package za.co.screenwise.app.lexicon;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.SortedMap;
import java.util.stream.Collectors;

/**
 * What an import did, or in a dry run would do. Holds counts, constants, language codes and the
 * version, never text, so its {@link #lines()} are safe to print and log.
 *
 * @param dryRun true when nothing was written
 * @param files how many files the data root holds
 * @param digest SHA-256 over them, as on the audit row; compare it with a checkout of the reviewed commit
 * @param lexiconByCategory ACTIVE entries in the files, by category
 * @param lexiconByLanguage ACTIVE entries in the files, by language (an entry counts once per language)
 * @param restrictedByListType ACTIVE restricted names in the files, by list type
 * @param tokensByKind vocabulary tokens in the files, by kind
 * @param lexicon what happens to lexicon rows
 * @param restrictedNames what happens to restricted-name rows
 * @param tokens what happens to vocabulary rows
 * @param version the new lexicon version, or empty when nothing changed or in a dry run
 */
public record ImportReport(
        boolean dryRun,
        int files,
        String digest,
        SortedMap<String, Integer> lexiconByCategory,
        SortedMap<String, Integer> lexiconByLanguage,
        SortedMap<String, Integer> restrictedByListType,
        SortedMap<String, Integer> tokensByKind,
        Changes lexicon,
        Changes restrictedNames,
        Changes tokens,
        OptionalLong version) {

    /** Rows in the files that are new, differ from the stored row, or match it. */
    public record Changes(int inserted, int updated, int unchanged) {

        boolean any() {
            return inserted + updated > 0;
        }

        int total() {
            return inserted + updated + unchanged;
        }

        @Override
        public String toString() {
            return total() + " (" + inserted + " new, " + updated + " changed, " + unchanged + " unchanged)";
        }
    }

    boolean changed() {
        return lexicon.any() || restrictedNames.any() || tokens.any();
    }

    /** A human-readable summary for the command line and the start-up log. */
    public List<String> lines() {
        List<String> lines = new ArrayList<>();
        if (dryRun) {
            lines.add(
                    changed()
                            ? "Dry run: nothing written; an import would record a new lexicon version"
                            : "Dry run: nothing written; nothing would change");
        } else if (version.isPresent()) {
            lines.add("Imported as lexicon version " + version.getAsLong());
        } else {
            lines.add("Import: nothing changed; the lexicon version is unchanged");
        }
        lines.add("files: " + files + ", sha256 " + digest);
        lines.add("lexicon entries: " + lexicon);
        lines.add("  by category: " + counts(lexiconByCategory));
        lines.add("  by language: " + counts(lexiconByLanguage));
        lines.add("restricted names: " + restrictedNames);
        lines.add("  by list type: " + counts(restrictedByListType));
        lines.add("vocabulary tokens: " + tokens);
        lines.add("  by kind: " + counts(tokensByKind));
        return lines;
    }

    private static String counts(Map<String, Integer> counts) {
        return counts.isEmpty()
                ? "none"
                : counts.entrySet().stream()
                        .map(count -> count.getKey() + " " + count.getValue())
                        .collect(Collectors.joining(", "));
    }
}
