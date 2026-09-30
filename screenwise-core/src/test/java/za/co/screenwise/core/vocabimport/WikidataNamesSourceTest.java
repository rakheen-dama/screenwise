package za.co.screenwise.core.vocabimport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class WikidataNamesSourceTest {

    @Test
    void importsTheSampleAnswerToTheExpectedBytesEveryTime(@TempDir Path work) throws IOException {
        Path answer = Files.write(work.resolve("answer.json"), Samples.resource("wikidata/answer.json"));

        List<Map<String, byte[]>> runs =
                Samples.importTwice(new WikidataNamesSource(), Samples.inputs(WikidataNamesSource.PIN, answer), work);

        assertThat(runs.get(0)).containsOnlyKeys(WikidataNamesSource.FIRST_NAMES, WikidataNamesSource.SURNAMES);
        for (String name : runs.get(0).keySet()) {
            assertThat(new String(runs.get(0).get(name), StandardCharsets.UTF_8))
                    .as(name)
                    .isEqualTo(Samples.text("wikidata/" + name));
            assertThat(runs.get(1).get(name)).as(name).isEqualTo(runs.get(0).get(name));
        }
    }

    @Test
    void refusesAnAnswerWithAnUnknownKindOfName(@TempDir Path work) throws IOException {
        Path answer = Files.writeString(
                work.resolve("answer.json"),
                "{\"results\":{\"bindings\":[{\"name\":{\"value\":\"Thabo\"},\"kind\":{\"value\":\"nick\"}}]}}");

        assertThatThrownBy(() -> new WikidataNamesSource().derive(Samples.inputs(WikidataNamesSource.PIN, answer)))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("kind");
    }
}
