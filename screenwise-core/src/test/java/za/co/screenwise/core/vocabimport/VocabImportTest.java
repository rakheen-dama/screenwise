package za.co.screenwise.core.vocabimport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class VocabImportTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 10, 1);

    @TempDir
    Path work;

    /** A pins file with the GeoNames pin not yet pinned, and a fetcher that serves {@code served}. */
    private record Setup(Path pinsFile, Fetcher fetcher) {}

    private Setup setUp(String served) throws IOException {
        byte[] zip = Files.readAllBytes(
                Samples.zip(work.resolve("served.zip"), Map.of("ZA.txt", Samples.resource("geonames/ZA.txt"))));
        byte[] body = served.equals("sample") ? zip : served.getBytes(StandardCharsets.UTF_8);
        Path pinsFile = Files.writeString(
                work.resolve("pins.tsv"),
                "# pins\n" + GeoNamesSource.PIN + "\thttps://example.org/ZA.zip\t" + "0".repeat(64) + "\t2026-09-30\n");
        return new Setup(pinsFile, new Fetcher(work.resolve("cache"), (url, target) -> Files.write(target, body)));
    }

    @Test
    void refreshingRePinsOnlyOnceTheSourceHasImported() throws IOException {
        Setup setup = setUp("sample");
        Path pinsFile = setup.pinsFile();
        Fetcher fetcher = setup.fetcher();

        List<String> log = VocabImport.run(
                List.of(new GeoNamesSource()),
                pinsFile,
                fetcher,
                Samples.syntheticLexicon(),
                work.resolve("out"),
                Optional.of(TODAY));

        assertThat(log).first().isEqualTo("geonames:");
        Pin pin = Pins.parse(Files.readString(pinsFile)).get(GeoNamesSource.PIN);
        assertThat(pin.retrieved()).isEqualTo(TODAY);
        assertThat(pin.sha256()).isNotEqualTo("0".repeat(64));
        assertThat(work.resolve("out/benign-vocab").resolve(GeoNamesSource.FILE))
                .exists();
    }

    @Test
    void aFailedImportLeavesThePinsAsTheyWere() throws IOException {
        Setup setup = setUp("not a zip archive");
        Path pinsFile = setup.pinsFile();
        Fetcher fetcher = setup.fetcher();
        String before = Files.readString(pinsFile);

        assertThatThrownBy(() -> VocabImport.run(
                        List.of(new GeoNamesSource()),
                        pinsFile,
                        fetcher,
                        Samples.syntheticLexicon(),
                        work.resolve("out"),
                        Optional.of(TODAY)))
                .isInstanceOf(IOException.class);
        assertThat(Files.readString(pinsFile)).isEqualTo(before);
        assertThat(work.resolve("out/benign-vocab").resolve(GeoNamesSource.FILE))
                .doesNotExist();
    }

    @Test
    void withoutRefreshTheFileMustMatchItsPin() throws IOException {
        Setup setup = setUp("sample");
        Path pinsFile = setup.pinsFile();
        Fetcher fetcher = setup.fetcher();

        assertThatThrownBy(() -> VocabImport.run(
                        List.of(new GeoNamesSource()),
                        pinsFile,
                        fetcher,
                        Samples.syntheticLexicon(),
                        work.resolve("out"),
                        Optional.empty()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("--refresh");
    }
}
