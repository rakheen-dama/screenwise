package za.co.screenwise.core.data;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Validates every file under the repository's {@code data/} directory, so that {@code verify} and
 * CI fail on bad data. Run it alone with
 * {@code ./mvnw -pl screenwise-core test -Dtest=DataDirectoryValidationTest}.
 *
 * <p>The files hold real offensive terms. A failure lists problems by file, line, id and rule only;
 * nothing here prints file contents.
 */
class DataDirectoryValidationTest {

    private static final Path DATA = findDataDirectory();

    @Test
    void everyDataFileIsValid() throws IOException {
        DataSetValidator validator = new DataSetValidator();
        Map<DataFileKind, Integer> counts = new EnumMap<>(DataFileKind.class);
        for (Path file : dataFiles()) {
            try (Reader in = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                counts.merge(validator.check(relative(file), in), 1, Integer::sum);
            }
        }

        assertThat(validator.problems())
                .withFailMessage(() -> "data/ has problems:\n"
                        + validator.problems().stream()
                                .map(DataProblem::toString)
                                .collect(Collectors.joining("\n")))
                .isEmpty();
        // Guards against a walk that silently finds nothing. The curated folders are allowed to be empty: they stay
        // empty until humans deliver H-002 to H-004, and examples/ always holds one file of each kind.
        assertThat(counts)
                .containsKeys(DataFileKind.LEXICON, DataFileKind.RESTRICTED_NAMES, DataFileKind.BENIGN_VOCABULARY);
    }

    @Test
    void theExampleFilesLoadForTheEngine() throws IOException {
        try (Reader in = open("examples/lexicon-synthetic.csv")) {
            assertThat(LexiconLoader.load("examples/lexicon-synthetic.csv", in))
                    .extracting(LexiconEntry::id)
                    .containsExactly("LEX-zz-0001", "LEX-zz-0002", "LEX-zz-0003", "LEX-zz-0004");
        }
        try (Reader in = open("examples/restricted-names-synthetic.csv")) {
            assertThat(RestrictedNameLoader.load("examples/restricted-names-synthetic.csv", in))
                    .extracting(RestrictedName::id)
                    .containsExactly("RN-0001", "RN-0002");
        }
        try (Reader in = open("examples/benign-vocab-synthetic.txt")) {
            assertThat(BenignVocabularyLoader.load("examples/benign-vocab-synthetic.txt", in)
                            .tokens())
                    .isNotEmpty();
        }
    }

    private static Reader open(String relativePath) throws IOException {
        return Files.newBufferedReader(DATA.resolve(relativePath), StandardCharsets.UTF_8);
    }

    private static List<Path> dataFiles() throws IOException {
        try (Stream<Path> walk = Files.walk(DATA)) {
            return walk.filter(Files::isRegularFile).sorted().toList();
        }
    }

    private static String relative(Path file) {
        return DATA.relativize(file).toString().replace('\\', '/');
    }

    /** Surefire runs in the module directory; walk up to the repository root rather than assume it. */
    private static Path findDataDirectory() {
        for (Path dir = Path.of("").toAbsolutePath(); dir != null; dir = dir.getParent()) {
            Path candidate = dir.resolve("data");
            if (Files.isRegularFile(candidate.resolve("README.md"))
                    && Files.isDirectory(candidate.resolve("examples"))) {
                return candidate;
            }
        }
        throw new IllegalStateException(
                "no data/ directory above " + Path.of("").toAbsolutePath());
    }
}
