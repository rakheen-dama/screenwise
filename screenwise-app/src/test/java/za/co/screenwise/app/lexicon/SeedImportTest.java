package za.co.screenwise.app.lexicon;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.env.MockEnvironment;

/** The start-up seed's own rules; what an import does is {@link DataImportTest}'s. */
class SeedImportTest {

    private static final Path EXAMPLES = Path.of("../data/examples");

    @TempDir
    Path root;

    private final FakeImportStore store = new FakeImportStore();
    private final DataImport dataImport = new DataImport(store);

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

    private SeedImport seed(String path, String... profiles) {
        return new SeedImport(new SeedProperties(path), dataImport, environment(profiles));
    }

    @Test
    void underTheE2eProfileItImportsTheDataRootAsTheSeedActor() {
        seed(root.toString(), "e2e").runIfConfigured();

        assertThat(store.lexicon).hasSize(4);
        assertThat(store.versions)
                .singleElement()
                .extracting(FakeImportStore.Version::actor)
                .isEqualTo("seed");
    }

    @Test
    void aRestartOverTheSameFilesRecordsNoNewVersion() {
        seed(root.toString(), "e2e").runIfConfigured();
        seed(root.toString(), "e2e").runIfConfigured();

        assertThat(store.versions).hasSize(1);
    }

    @Test
    void noPathMeansNoImport() {
        seed("", "e2e").runIfConfigured();
        seed("  ", "e2e").runIfConfigured();
        new SeedImport(new SeedProperties(null), dataImport, environment("e2e")).runIfConfigured();

        assertThat(store.transactions).isZero();
    }

    @Test
    void aPathOutsideTheE2eProfileStopsStartUpBeforeAnythingIsRead() {
        assertThatThrownBy(seed(root.toString(), "prod")::runIfConfigured)
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("screenwise.seed.path is set but the e2e profile is not active");
        assertThatThrownBy(seed(root.toString())::runIfConfigured).isInstanceOf(IllegalStateException.class);
        assertThat(store.transactions).isZero();
    }

    @Test
    void aPathThatIsNotADirectoryStopsStartUp() {
        assertThatThrownBy(seed(root.resolve("missing").toString(), "e2e")::runIfConfigured)
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("the data root is not a directory");
    }
}
