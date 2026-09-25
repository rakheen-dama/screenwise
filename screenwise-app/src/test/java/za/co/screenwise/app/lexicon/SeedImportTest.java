package za.co.screenwise.app.lexicon;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.env.MockEnvironment;
import za.co.screenwise.core.data.DataValidationException;
import za.co.screenwise.core.data.LexiconEntry;
import za.co.screenwise.core.data.RestrictedName;

class SeedImportTest {

    // The synthetic example files, the same ones prof-test seeds from.
    private static final Path EXAMPLES = Path.of("../data/examples");

    @TempDir
    Path root;

    private final RecordingStore store = new RecordingStore();

    @BeforeEach
    void copyExamples() throws IOException {
        Path examples = Files.createDirectories(root.resolve("examples"));
        try (Stream<Path> files = Files.list(EXAMPLES)) {
            for (Path file : files.toList()) {
                Files.copy(file, examples.resolve(file.getFileName()));
            }
        }
    }

    private static MockEnvironment environment(String... profiles) {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles(profiles);
        return environment;
    }

    private SeedImport seedImport(String path) {
        return new SeedImport(new SeedProperties(path), store, environment("e2e"));
    }

    @Test
    void importsEveryActiveEngineRowFromTheDataRootAndBumpsTheVersionOnce() {
        seedImport(root.toString()).runIfConfigured();

        assertThat(store.saves).singleElement().satisfies(data -> {
            assertThat(data.lexicon())
                    .extracting(LexiconEntry::id)
                    .containsExactly("LEX-zz-0001", "LEX-zz-0002", "LEX-zz-0003", "LEX-zz-0004");
            assertThat(data.restrictedNames()).extracting(RestrictedName::id).containsExactly("RN-0001", "RN-0002");
            assertThat(data.vocabularies()).hasSize(1);
            assertThat(data.tokenCount()).isPositive();
        });
        assertThat(store.summaries)
                .singleElement()
                .asString()
                .startsWith("seed: 4 lexicon entries, 2 restricted names, ");
    }

    @Test
    void anInvalidFileStopsTheImportBeforeAnythingIsWritten() throws IOException {
        Path lexicon = root.resolve("examples/lexicon-synthetic.csv");
        Files.writeString(
                lexicon,
                Files.readString(lexicon, StandardCharsets.UTF_8) + "LEX-zz-0001,duplicate,,en,PROFANITY,,HIGH,"
                        + "WHOLE_WORD,0,,ACTIVE,synthetic fixture,duplicate id\n",
                StandardCharsets.UTF_8);

        assertThatThrownBy(() -> seedImport(root.toString()).runIfConfigured())
                .isInstanceOf(DataValidationException.class)
                .hasMessageContaining("duplicate id");
        assertThat(store.saves).isEmpty();
    }

    @Test
    void anUnrecognisedFileIsAProblem() throws IOException {
        Files.writeString(root.resolve("stray.txt"), "anything", StandardCharsets.UTF_8);

        assertThatThrownBy(() -> seedImport(root.toString()).runIfConfigured())
                .isInstanceOf(DataValidationException.class)
                .hasMessageContaining("stray.txt");
        assertThat(store.saves).isEmpty();
    }

    @Test
    void draftCandidatesAreValidatedButNotImported() throws IOException {
        Path candidates = Files.createDirectories(root.resolve("candidates"));
        Files.writeString(
                candidates.resolve("wordlist.csv"),
                String.join(",", za.co.screenwise.core.data.LexiconLoader.COLUMNS) + "\n"
                        + "WL-zz-0001,zzcandidate,,en,PROFANITY,,LOW,WHOLE_WORD,0,,DRAFT,synthetic fixture,\n",
                StandardCharsets.UTF_8);

        seedImport(root.toString()).runIfConfigured();

        assertThat(store.saves.getFirst().lexicon())
                .extracting(LexiconEntry::id)
                .doesNotContain("WL-zz-0001");
    }

    @Test
    void noPathMeansNoImport() {
        seedImport("").runIfConfigured();
        seedImport("  ").runIfConfigured();
        new SeedImport(new SeedProperties(null), store, environment()).runIfConfigured();

        assertThat(store.saves).isEmpty();
    }

    @Test
    void aPathOutsideTheE2eProfileStopsStartUpBeforeAnythingIsRead() {
        SeedImport seed = new SeedImport(new SeedProperties(root.toString()), store, environment("prod"));

        assertThatThrownBy(seed::runIfConfigured)
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("screenwise.seed.path is set but the e2e profile is not active");
        assertThat(store.saves).isEmpty();
    }

    @Test
    void aPathWithNoProfileActiveStopsStartUpToo() {
        SeedImport seed = new SeedImport(new SeedProperties(root.toString()), store, environment());

        assertThatThrownBy(seed::runIfConfigured).isInstanceOf(IllegalStateException.class);
        assertThat(store.saves).isEmpty();
    }

    @Test
    void aPathThatIsNotADirectoryStopsStartUp() {
        assertThatThrownBy(() -> seedImport(root.resolve("missing").toString()).runIfConfigured())
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("screenwise.seed.path is not a directory");
    }

    private static final class RecordingStore implements SeedStore {

        final List<SeedData> saves = new ArrayList<>();
        final List<String> summaries = new ArrayList<>();

        @Override
        public long save(SeedData data, String changeSummary) {
            saves.add(data);
            summaries.add(changeSummary);
            return 2;
        }
    }
}
