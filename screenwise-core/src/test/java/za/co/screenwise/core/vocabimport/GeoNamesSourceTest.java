package za.co.screenwise.core.vocabimport;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class GeoNamesSourceTest {

    @Test
    void importsTheSampleDumpToTheExpectedBytesEveryTime(@TempDir Path work) throws IOException {
        Path zip = Samples.zip(
                work.resolve("ZA.zip"),
                Map.of(
                        "ZA.txt",
                        Samples.resource("geonames/ZA.txt"),
                        "readme.txt",
                        Samples.resource("geonames/readme.txt")));

        List<Map<String, byte[]>> runs =
                Samples.importTwice(new GeoNamesSource(), Samples.inputs(GeoNamesSource.PIN, zip), work);

        assertThat(runs.get(0)).containsOnlyKeys(GeoNamesSource.FILE);
        assertThat(new String(runs.get(0).get(GeoNamesSource.FILE), StandardCharsets.UTF_8))
                .isEqualTo(Samples.text("geonames/" + GeoNamesSource.FILE));
        assertThat(runs.get(1).get(GeoNamesSource.FILE)).isEqualTo(runs.get(0).get(GeoNamesSource.FILE));
    }
}
