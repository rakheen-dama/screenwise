package za.co.screenwise.app.lexicon;

import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalLong;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;
import za.co.screenwise.app.lexicon.ImportRows.LexiconRow;
import za.co.screenwise.app.lexicon.ImportRows.RestrictedRow;
import za.co.screenwise.app.lexicon.ImportRows.TokenRow;
import za.co.screenwise.core.data.BenignVocabulary;
import za.co.screenwise.core.data.BenignVocabularyLoader;
import za.co.screenwise.core.data.DataFileKind;
import za.co.screenwise.core.data.DataSetValidator;
import za.co.screenwise.core.data.DataValidationException;
import za.co.screenwise.core.data.LexiconEntry;
import za.co.screenwise.core.data.LexiconLoader;
import za.co.screenwise.core.data.RestrictedName;
import za.co.screenwise.core.data.RestrictedNameLoader;

/**
 * Imports a data root laid out like {@code data/} into the database: the Phase 1 way curated data
 * reaches production (docs/runbook/import.md), run as a command ({@link DataImportCommand}) or as
 * the {@code e2e} start-up seed ({@link SeedImport}).
 *
 * <ul>
 *   <li>The whole tree is validated first with the T-004 rules; any problem throws
 *       {@link DataValidationException} before the database is touched.
 *   <li>Only curated lexicon, restricted-name and vocabulary files, ACTIVE rows only (the loaders
 *       drop the rest). Rows absent from the files are left as they are.
 *   <li>Idempotent: each row is compared with the stored one and only rows that differ are written.
 *       If any were, one {@code lexicon_version} and one {@code audit_log} row (counts and ids only)
 *       are recorded in the same transaction; if none, nothing is written at all.
 *   <li>Never overwrites a lexicon row it did not create: imported rows carry the provenance prefix
 *       {@value #PROVENANCE_PREFIX}, and a stored row with an imported id and any other provenance
 *       (the console writes {@code console:<user>}) fails the import with
 *       {@link ImportRefusedException}, writing nothing.
 *   <li>The command refuses rows marked {@code unreviewed} (a lexicon provenance, a restricted
 *       name's legal basis, a vocabulary source), naming them and writing nothing: a production
 *       import needs the reviewer's provenance first (data/lexicon/README.md, ADR 0006). The
 *       {@code e2e} seed may import them, since it runs on test stacks only.
 *   <li>A dry run reads and compares the same way and writes nothing.
 * </ul>
 */
@Component
public final class DataImport {

    /** Marks a lexicon row as the importer's. */
    static final String PROVENANCE_PREFIX = "import:";

    private static final Pattern UNREVIEWED = Pattern.compile("\\bunreviewed\\b", Pattern.CASE_INSENSITIVE);

    /** Who is importing: the actor recorded on the version and audit row, and what it may import. */
    enum Caller {
        /** The command line: production data. */
        COMMAND("import", false),
        /** The {@code e2e} start-up seed: test stacks only. */
        SEED("seed", true);

        private final String actor;
        private final boolean allowsUnreviewed;

        Caller(String actor, boolean allowsUnreviewed) {
            this.actor = actor;
            this.allowsUnreviewed = allowsUnreviewed;
        }

        String actor() {
            return actor;
        }
    }

    private final ImportStore store;

    DataImport(ImportStore store) {
        this.store = store;
    }

    /**
     * Imports {@code root}, or with {@code dryRun} reports what an import would do.
     *
     * @param caller who is importing
     * @throws IllegalArgumentException if {@code root} is not a directory
     * @throws DataValidationException if any file breaks a rule; nothing is written
     * @throws ImportRefusedException if the caller may not import unreviewed rows and there are some,
     *     or an imported lexicon id belongs to a row the importer did not create; nothing is written
     * @throws UncheckedIOException if a file cannot be read
     */
    public ImportReport run(Path root, boolean dryRun, Caller caller) {
        if (!Files.isDirectory(root)) {
            throw new IllegalArgumentException("the data root is not a directory");
        }
        ImportData data;
        try {
            data = read(root);
        } catch (IOException e) {
            throw new UncheckedIOException("could not read the data root", e);
        }
        if (!caller.allowsUnreviewed && !data.unreviewed().isEmpty()) {
            throw new ImportRefusedException(
                    "these rows are marked unreviewed; a production import needs the reviewer's provenance first",
                    data.unreviewed());
        }
        List<LexiconRow> lexicon =
                data.lexicon().stream().map(ImportRows::lexicon).toList();
        List<RestrictedRow> restricted =
                data.restrictedNames().stream().map(ImportRows::restricted).toList();
        List<TokenRow> tokens = data.vocabularies().stream()
                .flatMap(vocabulary -> ImportRows.tokens(vocabulary).stream())
                .toList();
        return store.locked(tx -> apply(tx, data, lexicon, restricted, tokens, dryRun, caller.actor()));
    }

    private static ImportReport apply(
            ImportStore.Transaction tx,
            ImportData data,
            List<LexiconRow> lexicon,
            List<RestrictedRow> restricted,
            List<TokenRow> tokens,
            boolean dryRun,
            String actor) {
        Map<String, LexiconRow> storedLexicon =
                tx.lexicon(lexicon.stream().map(LexiconRow::id).toList());
        List<String> foreign = storedLexicon.values().stream()
                .filter(row -> !row.provenance().startsWith(PROVENANCE_PREFIX))
                .map(LexiconRow::id)
                .sorted()
                .toList();
        if (!foreign.isEmpty()) {
            throw new ImportRefusedException(
                    "these lexicon ids exist but were not created by the importer; give the file rows new ids",
                    foreign);
        }
        Diff<LexiconRow> lexiconDiff = Diff.of(lexicon, storedLexicon, LexiconRow::id);
        Diff<RestrictedRow> restrictedDiff = Diff.of(
                restricted,
                tx.restrictedNames(restricted.stream().map(RestrictedRow::id).toList()),
                RestrictedRow::id);
        Diff<TokenRow> tokenDiff = Diff.of(
                tokens,
                tx.tokens(data.vocabularies().stream()
                        .map(BenignVocabulary::source)
                        .distinct()
                        .toList()),
                TokenRow::key);

        OptionalLong version = OptionalLong.empty();
        boolean changed = lexiconDiff.changes().any()
                || restrictedDiff.changes().any()
                || tokenDiff.changes().any();
        if (changed && !dryRun) {
            if (!lexiconDiff.written().isEmpty()) {
                tx.writeLexicon(lexiconDiff.written());
            }
            if (!restrictedDiff.written().isEmpty()) {
                tx.writeRestrictedNames(restrictedDiff.written());
            }
            if (!tokenDiff.written().isEmpty()) {
                tx.writeTokens(tokenDiff.written());
            }
            version = OptionalLong.of(tx.recordVersion(
                    actor,
                    summary(lexiconDiff, restrictedDiff, tokenDiff),
                    audit(lexiconDiff, restrictedDiff, tokenDiff)));
        }
        return new ImportReport(
                dryRun,
                count(data.lexicon().stream().map(entry -> entry.category().name())),
                count(data.lexicon().stream().flatMap(entry -> entry.languages().stream())),
                count(data.restrictedNames().stream()
                        .map(name -> name.listType().name())),
                count(tokens.stream().map(TokenRow::kind)),
                lexiconDiff.changes(),
                restrictedDiff.changes(),
                tokenDiff.changes(),
                version);
    }

    private static String summary(Diff<LexiconRow> lexicon, Diff<RestrictedRow> restricted, Diff<TokenRow> tokens) {
        return "import: " + part(lexicon, "lexicon entries") + ", " + part(restricted, "restricted names") + ", "
                + part(tokens, "vocabulary tokens");
    }

    private static String part(Diff<?> diff, String what) {
        ImportReport.Changes changes = diff.changes();
        return (changes.inserted() + changes.updated()) + " " + what + " (" + changes.inserted() + " new, "
                + changes.updated() + " changed)";
    }

    private static Map<String, Object> audit(
            Diff<LexiconRow> lexicon, Diff<RestrictedRow> restricted, Diff<TokenRow> tokens) {
        Map<String, Object> audit = new HashMap<>();
        audit.put(
                "lexiconInserted",
                lexicon.inserted().stream().map(LexiconRow::id).toList());
        audit.put(
                "lexiconUpdated", lexicon.updated().stream().map(LexiconRow::id).toList());
        audit.put(
                "restrictedNamesInserted",
                restricted.inserted().stream().map(RestrictedRow::id).toList());
        audit.put(
                "restrictedNamesUpdated",
                restricted.updated().stream().map(RestrictedRow::id).toList());
        // Tokens are counted, not listed: they are words.
        audit.put("tokensInserted", tokens.inserted().size());
        audit.put("tokensUpdated", tokens.updated().size());
        return audit;
    }

    private static SortedMap<String, Integer> count(Stream<String> values) {
        SortedMap<String, Integer> counts = new TreeMap<>();
        values.forEach(value -> counts.merge(value, 1, Integer::sum));
        return counts;
    }

    /** File rows split by how they compare with the stored ones. */
    private record Diff<R>(List<R> inserted, List<R> updated, int unchanged) {

        static <R, K> Diff<R> of(List<R> rows, Map<K, R> stored, Function<R, K> key) {
            List<R> inserted = new ArrayList<>();
            List<R> updated = new ArrayList<>();
            int unchanged = 0;
            for (R row : rows) {
                R before = stored.get(key.apply(row));
                if (before == null) {
                    inserted.add(row);
                } else if (!before.equals(row)) {
                    updated.add(row);
                } else {
                    unchanged++;
                }
            }
            return new Diff<>(inserted, updated, unchanged);
        }

        List<R> written() {
            List<R> written = new ArrayList<>(inserted);
            written.addAll(updated);
            return written;
        }

        ImportReport.Changes changes() {
            return new ImportReport.Changes(inserted.size(), updated.size(), unchanged);
        }
    }

    private static ImportData read(Path root) throws IOException {
        List<Path> files;
        try (Stream<Path> walk = Files.walk(root)) {
            files = walk.filter(Files::isRegularFile).sorted().toList();
        }
        DataSetValidator validator = new DataSetValidator();
        for (Path file : files) {
            try (Reader in = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                validator.check(relative(root, file), in);
            }
        }
        if (!validator.problems().isEmpty()) {
            throw new DataValidationException(validator.problems());
        }
        List<LexiconEntry> lexicon = new ArrayList<>();
        List<RestrictedName> restrictedNames = new ArrayList<>();
        List<BenignVocabulary> vocabularies = new ArrayList<>();
        List<String> unreviewedVocabularies = new ArrayList<>();
        for (Path file : files) {
            String name = relative(root, file);
            try (Reader in = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                switch (DataFileKind.classify(name)) {
                    case LEXICON -> lexicon.addAll(LexiconLoader.load(name, in));
                    case RESTRICTED_NAMES -> restrictedNames.addAll(RestrictedNameLoader.load(name, in));
                    case BENIGN_VOCABULARY -> {
                        BenignVocabulary vocabulary = BenignVocabularyLoader.load(name, in);
                        vocabularies.add(vocabulary);
                        if (unreviewed(vocabulary.source())) {
                            unreviewedVocabularies.add(name);
                        }
                    }
                    default -> {
                        // Candidates, golden sets and documentation are not engine data.
                    }
                }
            }
        }
        List<String> unreviewed = new ArrayList<>();
        lexicon.stream()
                .filter(entry -> unreviewed(entry.provenance()))
                .map(LexiconEntry::id)
                .forEach(unreviewed::add);
        restrictedNames.stream()
                .filter(name -> unreviewed(name.legalBasis()))
                .map(RestrictedName::id)
                .forEach(unreviewed::add);
        unreviewed.addAll(unreviewedVocabularies);
        return new ImportData(lexicon, restrictedNames, vocabularies, unreviewed);
    }

    private static boolean unreviewed(String provenance) {
        return UNREVIEWED.matcher(provenance).find();
    }

    /** The path relative to the data root with {@code /} separators, as {@link DataFileKind} expects. */
    private static String relative(Path root, Path file) {
        return Objects.requireNonNull(root.relativize(file).toString()).replace('\\', '/');
    }
}
