package za.co.screenwise.core.testsupport;

import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import za.co.screenwise.core.EngineSnapshot;
import za.co.screenwise.core.SnapshotBuilder;
import za.co.screenwise.core.data.BenignVocabulary;
import za.co.screenwise.core.data.BenignVocabularyLoader;
import za.co.screenwise.core.data.LexiconEntry;
import za.co.screenwise.core.data.LexiconLoader;
import za.co.screenwise.core.data.RestrictedName;
import za.co.screenwise.core.data.RestrictedNameLoader;
import za.co.screenwise.core.policy.PolicyProfile;

/**
 * The repository's curated data (lexicon, restricted names, benign vocabulary) loaded through the
 * real loaders into one snapshot with the built-in profiles. The files hold real offensive terms:
 * nothing here prints them, and loader problems name file, line and id only.
 */
public final class RepositoryData {

    private static final Path DATA = DataDirectory.find();

    private RepositoryData() {}

    /** The curated golden-set directory. */
    public static Path goldenSet() {
        return DATA.resolve("golden-set");
    }

    public static EngineSnapshot snapshot(long lexiconVersion) {
        List<LexiconEntry> lexicon = new ArrayList<>();
        List<RestrictedName> names = new ArrayList<>();
        List<BenignVocabulary> vocabularies = new ArrayList<>();
        try {
            for (Path file : files("lexicon", ".csv")) {
                try (Reader in = open(file)) {
                    lexicon.addAll(LexiconLoader.load(relative(file), in));
                }
            }
            for (Path file : files("restricted-names", ".csv")) {
                try (Reader in = open(file)) {
                    names.addAll(RestrictedNameLoader.load(relative(file), in));
                }
            }
            for (Path file : files("benign-vocab", ".txt")) {
                try (Reader in = open(file)) {
                    vocabularies.add(BenignVocabularyLoader.load(relative(file), in));
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return new SnapshotBuilder(lexiconVersion)
                .lexicon(lexicon)
                .restrictedNames(names)
                .vocabularies(vocabularies)
                .profiles(PolicyProfile.builtIn())
                .build();
    }

    private static List<Path> files(String folder, String extension) throws IOException {
        try (Stream<Path> files = Files.list(DATA.resolve(folder))) {
            return files.filter(path -> path.getFileName().toString().endsWith(extension))
                    .sorted()
                    .toList();
        }
    }

    private static Reader open(Path file) throws IOException {
        return Files.newBufferedReader(file, StandardCharsets.UTF_8);
    }

    private static String relative(Path file) {
        return DATA.relativize(file).toString().replace('\\', '/');
    }
}
