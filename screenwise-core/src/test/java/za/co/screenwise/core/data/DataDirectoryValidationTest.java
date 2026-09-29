package za.co.screenwise.core.data;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestReporter;
import za.co.screenwise.core.testsupport.DataDirectory;
import za.co.screenwise.core.testsupport.goldenset.Baseline;
import za.co.screenwise.core.testsupport.goldenset.GoldenItem;
import za.co.screenwise.core.testsupport.goldenset.GoldenSetLoader;

/**
 * Validates every file under the repository's {@code data/} directory, so that {@code verify} and
 * CI fail on bad data. Run it alone with
 * {@code ./mvnw -pl screenwise-core test -Dtest=DataDirectoryValidationTest}.
 *
 * <p>The files hold real offensive terms. A failure lists problems by file, line, id and rule only;
 * nothing here prints file contents.
 */
class DataDirectoryValidationTest {

    private static final Path DATA = DataDirectory.find();

    @Test
    void everyDataFileIsValid(TestReporter reporter) throws IOException {
        DataSetValidator validator = new DataSetValidator();
        // Golden sets and their baseline need JSON, which core main does not have; test support reads them.
        GoldenSetLoader goldenSets = new GoldenSetLoader();
        List<DataProblem> goldenProblems = new ArrayList<>();
        Map<DataFileKind, Integer> counts = new EnumMap<>(DataFileKind.class);
        for (Path file : dataFiles()) {
            String path = relative(file);
            DataFileKind kind;
            try (Reader in = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                kind = validator.check(path, in);
            }
            counts.merge(kind, 1, Integer::sum);
            try (Reader in = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                if (kind == DataFileKind.GOLDEN_SET) {
                    goldenProblems.addAll(goldenSets.parse(path, in).problems());
                } else if (kind == DataFileKind.GOLDEN_SET_BASELINE) {
                    try {
                        Baseline.parse(path, in);
                    } catch (DataValidationException e) {
                        goldenProblems.addAll(e.problems());
                    }
                }
            }
        }
        // Findings do not fail the build (the lexicon wins at runtime); they are published for reviewers, by
        // file, line and entry id only.
        List<DataProblem> findings = validator.findings();
        reporter.publishEntry("data.crossDatasetFindings", String.valueOf(findings.size()));
        if (!findings.isEmpty()) {
            reporter.publishEntry(
                    "data.crossDatasetFindings.list",
                    findings.stream().map(DataProblem::toString).collect(Collectors.joining("\n")));
        }
        List<DataProblem> problems = new ArrayList<>(validator.problems());
        problems.addAll(goldenProblems);

        assertThat(problems)
                .withFailMessage(() -> "data/ has problems:\n"
                        + problems.stream().map(DataProblem::toString).collect(Collectors.joining("\n")))
                .isEmpty();
        // Guards against a walk that silently finds nothing. The curated folders are allowed to be empty: they stay
        // empty until humans deliver H-002 to H-004, and examples/ always holds one file of each kind.
        assertThat(counts)
                .containsKeys(
                        DataFileKind.LEXICON,
                        DataFileKind.RESTRICTED_NAMES,
                        DataFileKind.BENIGN_VOCABULARY,
                        DataFileKind.GOLDEN_SET,
                        DataFileKind.GOLDEN_SET_BASELINE);
    }

    @Test
    void theSyntheticGoldenItemsLoad() throws IOException {
        try (Reader in = open("examples/golden-set-synthetic.jsonl")) {
            assertThat(new GoldenSetLoader()
                            .parse("examples/golden-set-synthetic.jsonl", in)
                            .entriesOrThrow())
                    .extracting(GoldenItem::id)
                    .hasSize(18)
                    .startsWith("GS-ZZ-0001", "GS-ZZ-0002", "GS-ZZ-0003", "GS-ZZ-0004")
                    .endsWith("GS-ZZ-0018");
        }
    }

    @Test
    void theExampleFilesLoadForTheEngine() throws IOException {
        try (Reader in = open("examples/lexicon-synthetic.csv")) {
            assertThat(LexiconLoader.load("examples/lexicon-synthetic.csv", in))
                    .extracting(LexiconEntry::id)
                    .containsExactly(
                            "LEX-zz-0001",
                            "LEX-zz-0002",
                            "LEX-zz-0003",
                            "LEX-zz-0004",
                            "LEX-zz-0005",
                            "LEX-zz-0006",
                            "LEX-all-0001");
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
}
