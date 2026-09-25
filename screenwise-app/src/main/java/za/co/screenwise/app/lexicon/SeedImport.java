package za.co.screenwise.app.lexicon;

import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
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
 * Imports a data root into the database at start-up when {@code screenwise.seed.path} is set, and
 * bumps the lexicon version once. Test stacks only: the seed activates rows without two-person
 * approval or an audit trail, so a seed path outside the {@code e2e} profile stops start-up
 * rather than being honoured or silently ignored (the environment variable binds in any
 * profile). The whole tree is validated first with the T-004 rules; any
 * problem stops start-up before anything is written. Only curated lexicon, restricted-name and
 * vocabulary files are imported, ACTIVE rows only; candidates and golden sets are not.
 */
// SKELETON: completed by T-031 (importer as a command and console action, idempotent, audit-logged)
@Component
public final class SeedImport {

    private static final Logger log = LoggerFactory.getLogger(SeedImport.class);

    static final String PROFILE = "e2e";

    private final SeedProperties properties;
    private final SeedStore store;
    private final Environment environment;

    SeedImport(SeedProperties properties, SeedStore store, Environment environment) {
        this.properties = properties;
        this.store = store;
        this.environment = environment;
    }

    /**
     * Imports the configured data root, if one is configured.
     *
     * @throws DataValidationException if any file breaks a rule; nothing is written
     * @throws IllegalStateException if a path is set outside the {@code e2e} profile, or is not a directory
     */
    public void runIfConfigured() {
        String path = properties.path();
        if (path == null || path.isBlank()) {
            return;
        }
        if (!environment.matchesProfiles(PROFILE)) {
            throw new IllegalStateException("screenwise.seed.path is set but the e2e profile is not active");
        }
        try {
            importFrom(Path.of(path));
        } catch (IOException e) {
            throw new UncheckedIOException("could not read the seed data root", e);
        }
    }

    private void importFrom(Path root) throws IOException {
        if (!Files.isDirectory(root)) {
            throw new IllegalStateException("screenwise.seed.path is not a directory");
        }
        List<Path> files = files(root);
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
        for (Path file : files) {
            String name = relative(root, file);
            try (Reader in = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                switch (DataFileKind.classify(name)) {
                    case LEXICON -> lexicon.addAll(LexiconLoader.load(name, in));
                    case RESTRICTED_NAMES -> restrictedNames.addAll(RestrictedNameLoader.load(name, in));
                    case BENIGN_VOCABULARY -> vocabularies.add(BenignVocabularyLoader.load(name, in));
                    default -> {
                        // Candidates, golden sets and documentation are not engine data.
                    }
                }
            }
        }
        SeedData data = new SeedData(lexicon, restrictedNames, vocabularies);
        String summary = "seed: " + lexicon.size() + " lexicon entries, " + restrictedNames.size()
                + " restricted names, " + data.tokenCount() + " vocabulary tokens";
        long version = store.save(data, summary);
        log.info("Seed imported ({}); lexicon version {}", summary, version);
    }

    private static List<Path> files(Path root) throws IOException {
        try (Stream<Path> walk = Files.walk(root)) {
            return walk.filter(Files::isRegularFile).sorted().toList();
        }
    }

    /** The path relative to the data root with {@code /} separators, as {@link DataFileKind} expects. */
    private static String relative(Path root, Path file) {
        return root.relativize(file).toString().replace('\\', '/');
    }
}
